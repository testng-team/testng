Fixes # . <!-- Use "Refs #" when this pull request resolves only part of the issue. Delete the line when no issue applies. -->

### Cause

<!-- What was wrong, and how you reproduced it. Skip it when the change does not fix a problem. -->

### Evidence

<!--
See the acceptance criteria for what each kind of change needs:
https://github.com/testng-team/testng/blob/master/.github/CONTRIBUTING.md#pull-request-acceptance-criteria
-->

- **Red/green:** for a bug fix, the command, and the failure that it printed before the fix
- **Tests that ran:** the new or changed tests, confirmed from fresh result files, if any
- **Build and CI:** which checks passed locally, which passed on CI, and which did not run
- **Measurements:** base versus head, for a performance change only

### Did you remember to?

- [ ] Add test case(s), or say why the change needs none (documentation, dead code)
- [ ] Update `CHANGELOG.md`, under `## [Unreleased]`, for a user-visible change or an intentional behavior change
- [ ] Auto applied styling via `./gradlew autostyleApply`
- [ ] Checked the wording of any javadoc, comments or docs you touched, via
      `./gradlew writingStyleCheckChanges` ([writing style](https://github.com/testng-team/testng/blob/master/docs/WRITING_STYLE.md))

We encourage pull requests that:

* Add new features to TestNG (or)
* Fix bugs in TestNG

If your pull request involves fixing SonarQube issues then we would suggest that you please discuss this with the 
[TestNG-dev](https://groups.google.com/forum/#!forum/testng-dev) before you spend time working on it.

**Note:** For more information on contribution guidelines  please make sure you refer our [Contributing](https://github.com/testng-team/testng/blob/master/.github/CONTRIBUTING.md) section for detailed set of steps.
