# Contributing

## Workflow

1. Pick an issue in **Ready to pick up** on the [Sprint 2 board](https://github.com/users/LPuehringerStudent/projects/15),
   highest priority first (`priority: high`, `medium`, `low` labels). Assign yourself and move it to **In Progress**.
2. Create a branch from `main`:
   `<type>/<issue>-<short-name>`, for example `feat/22-connect-webuntis` or `fix/41-leave-by-dst`.
   Types: `feat`, `fix`, `docs`, `infra`, `test`, `refactor`, `spike`.
3. Commit in small steps. Message style: `feat(backend): add saved route endpoint (#22)`.
4. Open a pull request against `main`, move the issue to **In Review**, and write in the description:
   what changed, how you tested it, and `Closes #<issue>` (or `Part of #<issue>` if work remains).
5. Merge after CI is green and the review is approved. Use **squash merge** and delete the branch.
6. GitHub moves the issue to **Done** when the PR is merged. Once the whole Definition of Done is met (deployed and
   tested in operation on production, mock data allowed, accepted by the product owner), move it to **Done Done** by hand.
7. Log your hours in the teachers' time-tracking Excel on SharePoint (link from the teachers; not in this public repo); at the end of each sprint a copy goes to `docs/time-tracking/`.

## Reviews (M03)

- Every pull request needs one approval from a team member other than the author (`.github/CODEOWNERS`).
- Nobody merges with the admin bypass, also not the project lead. If a review is urgent, ask in Discord.
- Teammates are welcome to review too; answer every review comment before merging, or in a follow-up PR.
- **Non-blocking nits** (from people or the review bot) are fixed before merging when they are quick. Otherwise the
  reviewer opens a follow-up issue and links it in the approval, so nothing is lost once the PR is closed.
- **Stacked PRs:** if your PR builds on another open PR, say so at the top. Merge the base first, then rebase
  yours onto `main`; deleting the base branch closes PRs that still target it.

## CI

`.github/workflows/ci.yml` runs on every push and pull request:

- **backend:** `mvn verify` (tests need Docker for a temporary PostgreSQL). It also runs the code quality gates
  (see [Code conventions](#code-conventions)): formatting check, Checkstyle, `ArchitectureTest` and the coverage
  minimum. Afterwards CI checks that `docs/api/openapi.yaml` and the ArchUnit baseline are committed, and starts
  the API against an empty database. The coverage report is attached to the run as `backend-coverage`.
- **frontend:** Prettier check, ESLint, `ng test` and `ng build`.
- **lint:** shellcheck for `deploy/*.sh` and `.github/scripts/*.sh`, the CI script tests, actionlint for the workflows.
- **Tests required** (`tests-required.yml`, pull requests only): fails if production code (backend Java, frontend
  TypeScript or component templates) changed but no test did. The logic is in `.github/scripts/tests-changed.sh`,
  tested by `tests-changed.test.sh` in the **lint** job.
- **authors** (`check-authors.yml`): see below.

Run the same locally before pushing:

```sh
mvn -f backend/pom.xml verify                # formats the Java code, then runs all backend checks
npm --prefix frontend run format             # Prettier
npm --prefix frontend run lint               # ESLint (add -- --fix for automatic fixes)
npm --prefix frontend test -- --watch=false
npm --prefix frontend run build
```

## Commit authors

`check-authors.yml` fails if a commit's author or committer is not one of the team's GitHub accounts
(`LPuehringerStudent`, `ayan2310`, `BehrangEl11`, `David-Fruehwirt`), or if author, committer or
message names a bot or AI assistant. Set your Git email to one linked to your GitHub account:

```sh
git config user.email "<your GitHub email>"
```

## Rules from the specification

- Never log WebUntis keys, passwords or private school data (S01).
- Every private query goes through `CurrentStudent` (S02). See `backend/.../security/CurrentStudent.java`.
- No columns for passwords, home addresses, GPS, absence reasons or notes (L02).
- Database changes only through new Flyway migrations in `backend/src/main/resources/db/migration`;
  never edit a migration that is already on `main`.
- Times are stored as `timestamptz` in UTC (5.4).

## Code conventions

These rules apply to every pull request. Where a tool can check a rule, CI checks it. Everything else is for the
reviewer: if a rule is broken, ask for a change, even when the code works.

### TDD

- Write the failing test first, then the code that makes it pass, then clean up. A bug fix starts with a test
  that reproduces the bug.
- A pull request that changes production code also changes tests (`tests-required.yml`). Only pure refactorings,
  config and style changes may use the `no-tests-needed` label, with a sentence in the PR saying why.
- Test names say the behaviour: `rejectsAnInvalidDate()`, not `test2()`.
- No `Thread.sleep` in tests: inject a `Clock` and move it.

### Use Quarkus before writing our own code

Before writing a helper, check whether Quarkus or the JDK already has it. Examples from our code:

| Instead of | Use |
|---|---|
| `@QueryParam String from` + parsing by hand | `@RestQuery LocalDate from`, enums, `@BeanParam` records, Bean Validation (`@Pattern`, `@Size`) |
| `Clock.systemUTC()` / `Instant.now()` + a `useClock()` setter for tests | an injected `Clock` (CDI producer), replaced in tests with `QuarkusMock` |
| `java.net.http.HttpClient` + `JsonNode` | a REST client (`@RegisterRestClient`) with records |
| hand-written caches, locks and rate limits | `@CacheResult` (quarkus-cache), `@RateLimit`/`@Timeout`/`@Fallback` (fault tolerance) |
| many `@ConfigProperty` fields | one `@ConfigMapping` interface per feature |
| a health endpoint written by hand | a SmallRye `HealthCheck` |
| `try`/`catch` → error response in every resource | an exception mapper (`@ServerExceptionMapper`) |

The frontend follows the same idea: Angular's `HttpInterceptor`, pipes and `httpResource` before hand-written helpers.

### Structure

- Resources (`@Path`) only translate HTTP: read the request, call a service, return the result. Logic lives in
  services, which are easy to test without HTTP.
- A resource never calls another resource. Shared code goes into a service both inject.
- Feature packages depend on each other in one direction only (no cycles).
- Classes stay small: one reason to change. Methods stay under 60 lines and take at most 6 parameters.

### Naming

- Methods are verbs that say what they do: `parseDate()`, `escapeCsvCell()`, `formatDelayMinutes()`. Not
  `date()`, `cell()`, `number()`, `about()` or `handle()`. Record accessors such as `trip.date()` are fine.
- Variables and parameters are words, not letters. One letter is only allowed for a short loop index (`i`, `j`)
  and for unused values (`_`).
- One name means one thing: no two types called `Connection` in different packages.

### Formatting

- Java: [google-java-format](https://github.com/google/google-java-format), AOSP style (4 spaces), via Spotless.
  `mvn verify` formats the code for you; CI only checks it. Run `mvn -f backend/pom.xml spotless:apply` to format
  without building.
- Frontend: Prettier (`npm --prefix frontend run format`). Angular templates use strict whitespace, so formatting
  never changes what the user sees. If Prettier would still move a line break into visible text, put
  `<!-- prettier-ignore -->` above the element and say why.
- The commit that formatted everything is listed in `.git-blame-ignore-revs`. Run
  `git config blame.ignoreRevsFile .git-blame-ignore-revs` once so `git blame` skips it.

### Old code and the baselines

Old code broke many of these rules when the gates were added (#183). It is frozen in baselines that **only shrink**:

| Check | Baseline | When you fix old code |
|---|---|---|
| `ArchitectureTest` (ArchUnit) | `backend/src/test/resources/archunit_store/` | Run the test; it removes fixed violations. Commit the store (CI checks it). |
| Checkstyle | `backend/checkstyle-suppressions.xml` | Delete the check from the file's line (or the whole line). `CheckstyleBaselineTest` fails while a stale entry is left. |
| ESLint | `frontend/eslint-suppressions.json` | `npx eslint src --prune-suppressions` |

Never add to a baseline. New code follows every rule. When you change a file anyway, clean up what is in it.
