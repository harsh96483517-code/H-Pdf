from __future__ import annotations

import json
import os
import subprocess
from dataclasses import dataclass
from pathlib import Path

from releasing.project import Version

REPOSITORY = "mudlej/mj_pdf"
PROJECT_ID = "PVT_kwHOBpnh9s4BrqYP"
STATUS_FIELD = "PVTSSF_lAHOBpnh9s4BrqYPzhp8DS0"
STATUS_DONE = "c22db423"
SHIPPED_LABEL = "done"
BOARD_TOKEN = Path("~/.config/gh/project-token")

ITEMS_QUERY = """query($project: ID!, $after: String) {
  node(id: $project) { ... on ProjectV2 { items(first: 100, after: $after) {
    pageInfo { hasNextPage endCursor }
    nodes { id content { ... on Issue { number repository { nameWithOwner } } } } } } } }"""
SET_STATUS = """mutation($project: ID!, $item: ID!, $field: ID!, $option: String!) {
  updateProjectV2ItemFieldValue(input: {projectId: $project, itemId: $item, fieldId: $field,
    value: {singleSelectOptionId: $option}}) { projectV2Item { id } } }"""


@dataclass(frozen=True)
class Issue:
    number: int
    title: str
    open: bool
    shipped: bool


def gh(*arguments: str, token: str | None = None) -> str:
    environment = dict(os.environ)
    if token is not None:
        environment["GH_TOKEN"] = token
    result = subprocess.run(["gh", *arguments], capture_output=True, text=True, env=environment)
    if result.returncode != 0:
        raise RuntimeError(f"gh {arguments[0]} {arguments[1] if len(arguments) > 1 else ''} failed: "
                           f"{result.stderr.strip()[:300]}")
    return result.stdout


def milestone_title(version: Version) -> str:
    return f"v{version.name}"


def milestone_issues(version: Version) -> list[Issue]:
    output = gh("issue", "list", "-R", REPOSITORY, "--milestone", milestone_title(version), "--state", "all",
                "--limit", "500", "--json", "number,title,state,labels")
    return [Issue(item["number"], item["title"], item["state"] == "OPEN",
                  any(label["name"] == SHIPPED_LABEL for label in item["labels"]))
            for item in json.loads(output)]


def board_token() -> str:
    path = BOARD_TOKEN.expanduser()
    if not path.is_file():
        raise RuntimeError(f"no board token at {path}")
    return path.read_text(encoding="utf-8").strip()


def board_items(token: str) -> dict[int, str]:
    items = {}
    after = None
    while True:
        arguments = ["api", "graphql", "-f", f"query={ITEMS_QUERY}", "-f", f"project={PROJECT_ID}"]
        if after:
            arguments += ["-f", f"after={after}"]
        page = json.loads(gh(*arguments, token=token))["data"]["node"]["items"]
        for node in page["nodes"]:
            content = node.get("content") or {}
            if content.get("repository", {}).get("nameWithOwner") == REPOSITORY:
                items[content["number"]] = node["id"]
        if not page["pageInfo"]["hasNextPage"]:
            return items
        after = page["pageInfo"]["endCursor"]


def milestone_number(version: Version) -> int | None:
    milestones = json.loads(gh("api", f"repos/{REPOSITORY}/milestones?state=all&per_page=100"))
    return next((item["number"] for item in milestones if item["title"] == milestone_title(version)), None)


def plan(issues: list[Issue], items: dict[int, str]) -> tuple[list[str], list[str]]:
    actions = []
    notes = []
    for issue in sorted(issues, key=lambda issue: issue.number):
        if not issue.shipped:
            if issue.open:
                notes.append(f"#{issue.number} is open in the milestone without the {SHIPPED_LABEL} label, left as "
                             f"it is: {issue.title}")
            continue
        if issue.number in items:
            actions.append(f"move #{issue.number} to Done on the board")
        else:
            notes.append(f"#{issue.number} is not on the board")
        if issue.open:
            actions.append(f"close #{issue.number}: {issue.title}")
    return actions, notes


def run(version: Version, apply: bool) -> list[str]:
    issues = milestone_issues(version)
    if not issues:
        raise RuntimeError(f"no issues in the milestone {milestone_title(version)}")
    token = board_token()
    items = board_items(token)
    actions, notes = plan(issues, items)
    milestone = milestone_number(version)
    lines = notes[:]
    if milestone is None:
        lines.append(f"no milestone {milestone_title(version)} on GitHub")
    elif not any(issue.open and not issue.shipped for issue in issues):
        actions.append(f"close the milestone {milestone_title(version)}")
    else:
        lines.append(f"the milestone {milestone_title(version)} stays open while it has unshipped issues")
    if not apply:
        return lines + [f"would {action}" for action in actions] + ["dry run, run with --apply to do it"]
    for issue in sorted(issues, key=lambda issue: issue.number):
        if not issue.shipped:
            continue
        if issue.number in items:
            gh("api", "graphql", "-f", f"query={SET_STATUS}", "-f", f"project={PROJECT_ID}",
               "-f", f"item={items[issue.number]}", "-f", f"field={STATUS_FIELD}", "-f", f"option={STATUS_DONE}",
               token=token)
        if issue.open:
            gh("issue", "close", str(issue.number), "-R", REPOSITORY, "--reason", "completed")
    if milestone is not None and f"close the milestone {milestone_title(version)}" in actions:
        gh("api", "-X", "PATCH", f"repos/{REPOSITORY}/milestones/{milestone}", "-f", "state=closed")
    return lines + [f"did {action}" for action in actions]
