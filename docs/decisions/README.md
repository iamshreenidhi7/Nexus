# Architecture Decision Records

**Owner:** Person 4 (Database & API) — folder and template (IMPLEMENTATION_PLAN T2.7).
Each decision is written by whoever proposes it and approved by the owners named in
[AGENTS.md §15](../AGENTS.md).

An ADR records one significant decision that is **not** already settled in PRD.md,
ARCHITECTURE.md, DATABASE.md or API.md: a new library, a contract change (IC1–IC6),
a deviation from a governing document, or a choice between real alternatives that
future contributors would otherwise re-argue.

Decisions already listed in a governing document's "Decisions Requiring Approval"
table (for example DB1–DB6 in DATABASE.md §14) stay there; do not duplicate them here.

## How to add one

1. Copy [`0000-template.md`](0000-template.md) to `NNNN-short-title.md`, using the
   next free four-digit number. Numbers are never reused.
2. Fill it in with status **Proposed** and open a PR that contains only the ADR (and
   the governing-document change it requires, if any).
3. When the required reviewers approve, set status **Accepted** with the date and
   approvers, and add it to the index below in the same PR.
4. To reverse a decision, write a new ADR and set the old one to
   **Superseded by NNNN**. Accepted ADRs are otherwise never edited except for typos.

## Index

| # | Title | Status | Date |
|---|---|---|---|
| — | No ADRs yet | — | — |
