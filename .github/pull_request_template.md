## What changed

<!-- One or two sentences. Link the issue below. -->

Closes #

## How it was tested

<!-- Which test failed first, which tests you added, what you checked by hand (e.g. on 360 px). -->

## Checklist

Author ticks these before asking for review; the reviewer checks them (CONTRIBUTING.md, "Code conventions").

- [ ] **TDD:** the new behaviour has a test that failed before the change (or the PR has `no-tests-needed` and says why)
- [ ] **Quarkus first:** no hand-written helper where Quarkus, Angular or the JDK already has one
- [ ] **Structure:** logic in services, not in resources; no resource calls another resource
- [ ] **Names:** methods say what they do, no one-letter variables, no vague names like `date()` or `cell()`
- [ ] **Baselines:** nothing added to `archunit_store`, `checkstyle-suppressions.xml` or `eslint-suppressions.json`
- [ ] **API:** `docs/api/openapi.yaml` regenerated if an endpoint changed
- [ ] **Privacy:** private queries go through `CurrentStudent` (S02); no keys or school data in logs (S01)
