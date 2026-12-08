#!/usr/bin/env ruby

require 'shellwords'
require 'tmpdir'

require_relative 'release_tag_steps'

PUBLIC_GITHUB_REPO = "stripe/stripe-android"
PUBLIC_GITHUB_REMOTE = "https://github.com/#{PUBLIC_GITHUB_REPO}.git"
PUBLIC_RELEASE_BRANCH = "master"
# Local copy of public master, maintained by sdk_export.py.
PUBLIC_RELEASE_REF = "refs/export/public-master"

def sync_to_public_github
    return if skip_public_release?

    raise "Release source has not been checked out." if @release_source_sha.nil? && !@is_dry_run

    exporter = File.expand_path('../../../ci/export/sdk_export.py', __dir__)
    command = ["python3", exporter, "--internal", @release_source_sha || "HEAD"]
    branch = "export/release-#{@version}"
    if @is_dry_run
        execute_or_fail(Shellwords.join(command + ["build", "--branch", branch]))
        return
    end

    fetch_public_release
    unless public_release_commit
        prs = github_api(
            "repos/#{PUBLIC_GITHUB_REPO}/pulls",
            hostname: "github.com",
            params: { state: "open", head: "stripe:#{branch}", base: PUBLIC_RELEASE_BRANCH },
        )
        if prs.empty?
            execute_or_fail(Shellwords.join(command + ["build", "--branch", branch, "--write", "--public", PUBLIC_RELEASE_REF]))
            execute_or_fail(Shellwords.join(command + ["push", "--branch", branch, "--execute"]))
        else
            puts "Public sync PR: #{prs.first.html_url}"
        end

        rputs "Have the public sync PR reviewed and merged with a merge commit, then continue."
        wait_for_user
    end

    execute_or_fail(Shellwords.join(["python3", exporter, "--internal", "origin/#{PUBLIC_RELEASE_BRANCH}", "verify"]))
    verify_public_release_commit
end

# Fetches internal and public master so that a resumed deploy can find the public release commit.
def fetch_public_release
    public_git(".", "fetch", "origin", PUBLIC_RELEASE_BRANCH)
    public_git(".", "fetch", "--no-tags", PUBLIC_GITHUB_REMOTE, "+refs/heads/#{PUBLIC_RELEASE_BRANCH}:#{PUBLIC_RELEASE_REF}")
end

def create_public_release_tag
    return if skip_public_release?

    if @is_dry_run
        rputs "Dry run: skipping public release tag #{release_tag_name}."
        return
    end

    commit = verify_public_release_commit
    # Internal and public tags have the same name but point to different histories.
    # Use a work tree because pre-push hooks may require one, even for a tag push.
    Dir.mktmpdir('stripe-android-public-release-') do |repo|
        public_git(repo, "init")
        public_git(repo, "remote", "add", "origin", PUBLIC_GITHUB_REMOTE)

        if remote_git_tag_exists?(release_tag_name, repo: repo)
            public_git(repo, "fetch", "--no-tags", "--depth=1", "origin", "refs/tags/#{release_tag_name}:refs/tags/#{release_tag_name}")
            actual = git_commit_for_ref("refs/tags/#{release_tag_name}", repo: repo)
            raise "Public tag #{release_tag_name} points to #{actual}, expected #{commit}." unless actual == commit
        else
            public_git(repo, "fetch", "--no-tags", "--depth=1", "origin", commit)
            name, email = public_git(".", "var", "GIT_COMMITTER_IDENT").match(/\A(.*) <(.*)> \d+ [+-]\d+\z/).captures
            gnupg_env do |env|
                Subprocess.check_call(
                    ["git", "-C", repo, "tag", "-s", "-u", gnupg_key_id,
                     "-m", "Version #{@version}", release_tag_name, commit],
                    env: env.merge("GIT_COMMITTER_NAME" => name, "GIT_COMMITTER_EMAIL" => email),
                )
            end
            public_git(repo, "push", "origin", "refs/tags/#{release_tag_name}")
        end
    end
end

def create_public_github_release
    return if skip_public_release?

    if @is_dry_run
        rputs "Dry run: skipping public GitHub release #{release_tag_name}."
        return
    end

    commit = verify_public_release_commit
    tag = github_api("repos/#{PUBLIC_GITHUB_REPO}/git/ref/tags/#{release_tag_name}", hostname: "github.com").object
    while tag.type == "tag"
        tag = github_api("repos/#{PUBLIC_GITHUB_REPO}/git/tags/#{tag.sha}", hostname: "github.com").object
    end
    unless tag.type == "commit" && tag.sha == commit
        raise "Public tag #{release_tag_name} does not point to #{commit}."
    end

    path = "repos/#{PUBLIC_GITHUB_REPO}/releases"
    existing = github_api("#{path}/tags/#{release_tag_name}", hostname: "github.com", allow_not_found: true)
    if existing
        raise "GitHub release #{release_tag_name} is still a draft." if existing.draft

        puts "GitHub release already exists: #{existing.html_url}"
        return
    end

    release = github_api(
        path,
        hostname: "github.com",
        method: "POST",
        params: {
            tag_name: release_tag_name,
            target_commitish: commit,
            name: "stripe-android #{release_tag_name}",
            body: public_release_notes(commit),
            draft: false,
            prerelease: false,
            make_latest: @is_older_version ? "false" : "true",
        },
    )
    puts "GitHub release: #{release.html_url}"
end

private def skip_public_release?
    return false if @deploy_branch == PUBLIC_RELEASE_BRANCH

    rputs "Skipping public GitHub release steps: #{@deploy_branch} is not #{PUBLIC_RELEASE_BRANCH}."
    true
end

private def public_git(repo, *args)
    stdout, stderr, status = Open3.capture3("git", "-C", repo, *args)
    raise "git #{args.join(' ')} failed: #{stderr}" unless status.success?

    stdout.strip
end

private def public_release_commit
    log = public_git(".", "log", "--format=%H%x09%(trailers:key=Internal-Commit,valueonly,separator=%x2C)",
                     "--fixed-strings", "--grep=Internal-Commit: #{@release_source_sha}", PUBLIC_RELEASE_REF)
    log.each_line do |line|
        commit, internal = line.strip.split("\t", 2)
        return commit if internal == @release_source_sha
    end
    nil
end

private def verify_public_release_commit
    commit = public_release_commit
    raise "Public #{PUBLIC_RELEASE_BRANCH} does not contain release #{@version}. Merge the public sync PR and retry the sync step." unless commit

    public_tree = public_git(".", "rev-parse", "#{commit}^{tree}")
    internal_tree = public_git(".", "rev-parse", "#{@release_source_sha}:stripe-android")
    raise "Public release tree does not match the internal release source." unless public_tree == internal_tree

    version = public_git(".", "show", "#{commit}:VERSION")
    raise "Public release VERSION is #{version}, expected #{@version}." unless version == @version

    commit
end

private def public_release_notes(commit)
    changelog = public_git(".", "show", "#{commit}:CHANGELOG.md")
    section = changelog.match(/^## #{Regexp.escape(@version)} - [^\n]+\n(.*?)(?=^## |\z)/m)
    raise "CHANGELOG.md has no release notes for #{@version}." unless section && !section[1].strip.empty?

    "#{section[1].strip}\n\nSee the [changelog](https://github.com/#{PUBLIC_GITHUB_REPO}/blob/#{release_tag_name}/CHANGELOG.md) for more details."
end
