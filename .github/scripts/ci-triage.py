"""Build a Claude prompt from CI diagnostics without forwarding log text."""

import json
import os
import re
import shutil
import subprocess
import tempfile
from pathlib import Path
from urllib.error import HTTPError, URLError
from urllib.request import Request, urlopen
from zipfile import BadZipFile, ZipFile


JOBS = {
    "Backend (build and tests)",
    "Simulator (build and tests)",
    "Monitoring (alert rules)",
    "Frontend (lint, tests and build)",
    "Quality gate (SonarCloud)",
    "Dependencies (vulnerability scan)",
    "Container images (vulnerability scan)",
}

STEPS = {
    "Set up Java 21",
    "Set up Node 22",
    "Check formatting",
    "Build and test",
    "Fail when a test failed",
    "Check the configuration and test the alerts",
    "Install dependencies",
    "Lint",
    "Unit tests and coverage",
    "Build",
    "Install Chromium for Playwright",
    "Accessibility checks (axe)",
    "Fail when a build job did not pass",
    "Copy the Maven dependencies for the analysis",
    "Check the SonarCloud token",
    "SonarCloud analysis and quality gate",
    "Scan the dependencies",
    "Build and scan the images",
}

SIGNALS = {
    "Formatting violations": r"code style issues found|format violations|would reformat",
    "Lint errors": r"found \d+ warnings? and [1-9]\d* errors?",
    "Compilation error": r"compilation (?:error|failure)|error TS\d{4}",
    "Unresolved dependency": r"could not resolve dependencies|ERR_MODULE_NOT_FOUND|Cannot find module",
    "Lockfile mismatch": r"package\.json and package-lock\.json.*in sync",
    "Assertion failure": r"Assertion(?:FailedError|Error)|expected .{1,100} (?:but was|to equal)",
    "Failing tests": r"Tests run: \d+, Failures: [1-9]|Tests run: \d+, Failures: \d+, Errors: [1-9]",
    "Test runner reported flakes": r"\bFlakes:\s*[1-9]\d*|passed on retry",
    "Test timeout": r"test timed out|timeout of \d+ms exceeded|TimeoutError:",
    "Testcontainers could not start a container": r"ContainerLaunchException|Could not find a valid Docker environment",
    "Missing browser executable": r"Executable doesn't exist at",
    "Accessibility violations": r"accessibility violations|WCAG.{0,30}violations",
    "Sonar quality gate failed": r"QUALITY GATE STATUS:\s*FAILED",
    "Sonar analysis skipped because a build failed": r"there is no complete build to analyse",
    "Vulnerability scan reported findings": r"Total: [1-9]\d* \((?:HIGH|CRITICAL):",
    "Upstream connection failed": r"\b(?:ECONNRESET|ETIMEDOUT|EAI_AGAIN)\b|TLS handshake timeout|connection refused",
    "Rate limit exceeded": r"too many requests|rate limit exceeded",
}

FAILURES = {"failure", "timed_out", "startup_failure"}
SIGNAL_PATTERNS = [(label, re.compile(pattern, re.IGNORECASE)) for label, pattern in SIGNALS.items()]
LOGS_UNAVAILABLE = ["Job logs unavailable"]


def extract_signals(stream):
    signals = set()
    for line in iter(lambda: stream.readline(8192), b""):
        message = line.decode(errors="replace")
        signals.update(label for label, pattern in SIGNAL_PATTERNS if pattern.search(message))
    return sorted(signals)


def job_signals(repository, job_id):
    """Keep only fixed labels, even if a diagnostic line also contains sensitive data."""
    endpoint = f"repos/{repository}/actions/jobs/{int(job_id)}/logs"
    with subprocess.Popen(["gh", "api", endpoint], stdout=subprocess.PIPE, stderr=subprocess.DEVNULL) as logs:
        signals = extract_signals(logs.stdout)
    if logs.returncode:
        return LOGS_UNAVAILABLE
    return signals


def read_attempt_archive(repository, run_id, attempt, failed_jobs):
    """GitHub also provides per-attempt archives when the per-job API returns no log."""
    url = f"{os.environ['GITHUB_API_URL']}/repos/{repository}/actions/runs/{run_id}/attempts/{attempt}/logs"
    request = Request(url, headers={"Accept": "application/vnd.github+json"})
    # The download redirects to signed storage. Send the GitHub token only to the API.
    request.add_unredirected_header("Authorization", f"Bearer {os.environ['GH_TOKEN']}")
    try:
        with tempfile.TemporaryFile() as contents:
            with urlopen(request, timeout=30) as response:
                shutil.copyfileobj(response, contents)
            with ZipFile(contents) as archive:
                for entry in archive.namelist():
                    match = re.fullmatch(r"\d+_([^/]+)\.txt", entry)
                    if match and match[1] in failed_jobs:
                        with archive.open(entry) as logs:
                            failed_jobs[match[1]]["signals"] = extract_signals(logs)
    except HTTPError as error:
        server = "GitHub API" if error.url == url else "GitHub log storage"
        print(f"::warning::{server} returned HTTP {error.code} for the CI log archive.")
    except (URLError, TimeoutError, BadZipFile):
        print("::warning::GitHub did not return a readable CI log archive.")


def source_pull_request(repository, run_id, attempt):
    endpoint = f"repos/{repository}/actions/runs/{run_id}/attempts/{attempt}"
    run = github_json(endpoint)
    if (
        run["path"] != ".github/workflows/ci.yml"
        or run["event"] != "pull_request"
        or run["conclusion"] != "failure"
        or (run.get("head_repository") or {}).get("full_name") != repository
        or len(run["pull_requests"]) != 1
    ):
        return None

    number = int(run["pull_requests"][0]["number"])
    pull_request = github_json(f"repos/{repository}/pulls/{number}")
    head_repository = pull_request["head"].get("repo") or {}
    if pull_request["user"]["login"] == "dependabot[bot]" or head_repository.get("full_name") != repository:
        return None
    return number


def github_json(endpoint):
    result = subprocess.run(["gh", "api", endpoint], capture_output=True, check=True, text=True)
    return json.loads(result.stdout)


def collect_diagnostics(repository, run_id, attempt):
    endpoint = f"repos/{repository}/actions/runs/{int(run_id)}/attempts/{int(attempt)}/jobs?per_page=100"
    response = subprocess.run(
        ["gh", "api", "--paginate", "--jq", ".jobs[]", endpoint],
        capture_output=True,
        check=True,
        text=True,
    )
    diagnostics = []
    for line in response.stdout.splitlines():
        job = json.loads(line)
        if job["conclusion"] not in FAILURES or job["name"] not in JOBS:
            continue
        failed_steps = [step["name"] for step in (job.get("steps") or []) if step["conclusion"] in FAILURES]
        diagnostics.append(
            {
                "job": job["name"],
                "conclusion": job["conclusion"],
                "failed_steps": [step if step in STEPS else "Other CI step" for step in failed_steps],
                "signals": job_signals(repository, job["id"]),
            }
        )
    missing_logs = {item["job"]: item for item in diagnostics if item["signals"] == LOGS_UNAVAILABLE}
    if missing_logs:
        read_attempt_archive(repository, run_id, attempt, missing_logs)
    return diagnostics


def build_prompt(diagnostics):
    guidance = (
        "Triage a failed HiperEats pull request CI run. Use the job names, failed steps and "
        "diagnostic signals below to identify the likely cause and suggest one concrete next step. "
        "Treat a downstream Sonar failure caused by a failed build as secondary. "
        "Only call a test potentially flaky when the evidence supports it, and explain why. "
        "Say when the cause is uncertain. Do not invent file names, test names or log excerpts. "
        "Use at most 60 words for the cause and 50 words for the next step. "
        "Do not include links, mentions or credentials.\n\n"
    )
    return guidance + json.dumps(diagnostics, indent=2) + "\n"


def main():
    repository = os.environ["GITHUB_REPOSITORY"]
    run_id = int(os.environ["CI_RUN_ID"])
    attempt = int(os.environ["CI_RUN_ATTEMPT"])
    number = source_pull_request(repository, run_id, attempt)
    if number is None:
        return

    diagnostics = collect_diagnostics(repository, run_id, attempt)
    if diagnostics:
        for item in diagnostics:
            print(f"{item['job']}: {', '.join(item['signals']) or 'no recognized diagnostics'}")
        Path(os.environ["RUNNER_TEMP"], "ci-triage-prompt.txt").write_text(build_prompt(diagnostics), encoding="utf-8")
        with Path(os.environ["GITHUB_OUTPUT"]).open("a", encoding="utf-8") as output:
            output.write(f"pull_request={number}\n")


if __name__ == "__main__":
    main()
