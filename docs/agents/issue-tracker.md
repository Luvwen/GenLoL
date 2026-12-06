# Issue tracker: Jira (KAN)

Issues and specs for this repo live in Jira, project **KAN** at genlol.atlassian.net.

## Golden rule

Every write to Jira (create, edit, link, label, comment, move, close) goes through the **`/jira-tareas` skill**. Never call the Atlassian write tools directly. The skill handles the epic, description, use cases, acceptance criteria, tests, security and summary, and asks for approval before publishing anything.

## Conventions

- A **spec** (`/to-spec`) is a KAN **epic**.
- **Implementation tickets** (`/to-tickets`) are child cards of that epic, one card per ticket, never one combined card.
- Triage state is a Jira label (see `triage-labels.md`).
- Conversation history lives in Jira comments.

## When a skill says "publish to the issue tracker"

Invoke `/jira-tareas` with the content to publish. Nothing is published without the user's confirmation.

## When a skill says "fetch the relevant ticket"

Read it with `getJiraIssue` using its key (`KAN-NN`), or search with JQL (`project = KAN AND ...`). Reads may call the Atlassian tools directly.

## Wayfinding operations

Used by `/wayfinder`. The **map** is an epic with one **child** card per ticket.

- **Map**: the epic's description (Notes / Decisions-so-far / Fog).
- **Child ticket**: a child card of the epic, with the question in its description and a type label (`research`/`prototype`/`grilling`/`task`).
- **Blocking**: "is blocked by" issue links. A card is unblocked when every card blocking it is Done.
- **Frontier**: JQL for the epic's children that are open, unblocked and unassigned/not In Progress; lowest key wins.
- **Claim**: move the card to In Progress before any work.
- **Resolve**: add a comment with an `## Answer` heading, move the card to Done, then add a pointer (gist + key) to the epic's Decisions-so-far.
