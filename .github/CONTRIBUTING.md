# Contributing to TestNG

Thank you for wanting to help TestNG!

TestNG is looked after by a small group of maintainers, and every change needs one of them to review
it. Writing code has become fast. Reviewing it has not. So before you write a lot of code, please
talk to us. We can tell you whether the change fits, and you avoid work that we cannot merge.

This page is long, so go straight to the part you need:

| You want to | Read |
|---|---|
| Ask a question or report a bug | [Need help?](#need-help) |
| Find something to work on | [Choosing an issue](#choosing-an-issue) |
| Know what we expect from you, with or without AI tools | [Your responsibilities](#your-responsibilities) |
| Build and test the code | [Working with the codebase](#working-with-the-codebase) |
| Get your pull request merged | [Pull request acceptance criteria](#pull-request-acceptance-criteria) |
| Report a vulnerability | [Security and confidentiality](#7-security-and-confidentiality), never a public issue |

When we write "must", we mean it as a rule. The
[acceptance criteria](#pull-request-acceptance-criteria) are rules too, for every pull request. The
rest is advice.

# Need help? 
Before opening a new issue, did you ask your question on

* [Google group](https://groups.google.com/group/testng-users)
* [StackOverflow](https://stackoverflow.com/questions/tagged/testng)

If you posted on both sites, please provide the link to the other question to avoid duplicating the answer.

# Are you sure it is a TestNG bug?
Before posting the issue, try to reproduce the issue in [a shell window](https://testng.org/doc/documentation-main.html#running-testng).

If the problem does not exist with the shell, first check if the issue exists on the bugtracker of the runner, and open an issue there first:

* Eclipse: [Issues Page](https://github.com/testng-team/testng-eclipse/issues)
* IntelliJ: [Issues Page](https://youtrack.jetbrains.com/issues?q=Subsystem:%20%7BJava.%20Tests.%20TestNG%7D)
* Maven: [Issues Page](https://github.com/apache/maven-surefire/issues)
* Gradle: [Issues Page](https://github.com/gradle/gradle/issues)

# Which version are you using?
Always make sure your issue is happening on the latest TestNG version. Bug reports occurring on older versions will not be looked at quickly.

# Reporting a bug

Please search the [existing issues](https://github.com/testng-team/testng/issues?q=is%3Aissue) first,
because someone may have reported the same bug.

What helps us most is a small test that shows the problem. Put it in the issue, or link to a
repository that contains it. You can find examples in `testng-core/src/test/`.

A good bug report is already a real contribution, so you do not need to fix the bug as well. If you
would like to, tell us in the issue, then read on.

# Choosing an issue

You may be used to projects that point newcomers to easy issues. We do not, because even a small
patch needs a full review. We would rather help you find an issue that matters to the project and
that is clear enough to start.

## Where to look

These [candidate issues](https://github.com/testng-team/testng/issues?q=is%3Aissue+is%3Aopen+no%3Aassignee+milestone%3A%2A+-label%3A%22status%3A+needs+triage%22+-label%3A%22status%3A+needs+discussion%22+-label%3A%22status%3A+needs+reproducer%22+-label%3A%22status%3A+waiting+for+reporter%22+-label%3A%22status%3A+blocked%22) are a good place to start.
They have a milestone, no assignee, and no label that says they are waiting or blocked. The discussion
tells you whether one is really free. From there:

- To help with the next release, open the first of the
  [milestones sorted by due date](https://github.com/testng-team/testng/milestones?state=open&sort=due_date&direction=asc).
- To work on what we most want in a release, look at the
  [release objectives](https://github.com/testng-team/testng/issues?q=is%3Aissue+is%3Aopen+no%3Aassignee+milestone%3A%2A+-label%3A%22status%3A+needs+triage%22+-label%3A%22status%3A+needs+discussion%22+-label%3A%22status%3A+needs+reproducer%22+-label%3A%22status%3A+waiting+for+reporter%22+-label%3A%22status%3A+blocked%22+label%3A%22roadmap%3A+committed%22).
- To find issues where we are asking for help, look at
  [help wanted](https://github.com/testng-team/testng/issues?q=is%3Aissue+is%3Aopen+no%3Aassignee+milestone%3A%2A+-label%3A%22status%3A+needs+triage%22+-label%3A%22status%3A+needs+discussion%22+-label%3A%22status%3A+needs+reproducer%22+-label%3A%22status%3A+waiting+for+reporter%22+-label%3A%22status%3A+blocked%22+label%3A%22contribution%3A+help+wanted%22).

Pick an issue that says what should change and how we will know that it works. If that part is
missing, you can help by working it out with us in the comments.

A milestone tells you what we would like to ship, and roughly when. It is not a promise, and it does
not mean that the issue is ready. The discussion usually tells you more than the labels do. If you
wonder what a label means, see [LABELS.md](LABELS.md).

## Before you start

Read the whole discussion, including any issue that it depends on. Then check the
[open pull requests](https://github.com/testng-team/testng/pulls), in case someone has already
started.

If the issue is free, leave a comment to say that you would like to take it. When there is more than
one way to solve it, tell us which one you have in mind and why. A few sentences are enough.

Then wait for a maintainer to assign the issue to you, or to say yes in a comment. You must have that
answer before you start any significant work. In the rest of this guide, we call this coordination:
you ask in the issue, and a maintainer says yes. The maintainers are listed in
[CODEOWNERS](CODEOWNERS).

If the issue is already assigned to someone else, you must first agree with that person, or with a
maintainer, in the issue.

## Changes to discuss first

Some changes need a conversation before any code, because we may not want them, or may want them done
differently:

- New features, and changes to the public API or to documented behavior.
- Large refactoring work and cleanups, such as fixing a batch of static analysis warnings.
- Issues that we have not triaged yet, or that carry `status: needs discussion`.
- Anything outside the current milestones.

If there is no issue yet, open one. Start with the problem you have, then tell us about your solution
and the other options you thought of.

## Changes that need no coordination

You can send these pull requests without asking us first:

- A fix for a typo, a broken link, or a small mistake in the documentation.
- A small correction that clearly does not change behavior, such as a wrong comment.
- An urgent fix, for example when the build on `master` is broken. Tell us why it is urgent.
- An automated dependency update.

Any other bug fix needs coordination, even a small one, because a small change can still break
someone's tests. If the issue is assigned to someone else, you must agree with
that person or a maintainer in every case.

These pull requests still have to meet the
[acceptance criteria](#pull-request-acceptance-criteria). If your pull request was already open when
we added these coordination rules, they do not apply to it.

## While you work

Let us know in the issue if your plan changes. If you run out of time, tell us that too. It happens
to everyone, and it lets someone else continue.

You can open a draft pull request early if you want to know whether you are on the right track. If
you already have pull requests open, please finish those and answer their reviews before you open
more. They will be merged sooner, and with fewer conflicts.

## If you did not ask first

We may postpone or decline a pull request that nobody discussed with us, even when the code is good.
We do not like doing that, but we review the planned work first.

## What you can expect from us

We ask you to wait for an answer, so we owe you one. As maintainers, we:

- Go through the requests for assignment regularly, and answer yes, no, or with a question.
- Tell you why when we postpone or decline your work.
- Try to reach you before we give an inactive issue to someone else.
- Try to reach you before we close or take over an inactive pull request. If we continue your work,
  you keep the credit for it.

# Your responsibilities

You are welcome to use AI tools, and you do not have to tell us. We ask the same of everyone,
because a reviewer needs to talk to someone who knows the change. When you send a pull request, you
must:

- Understand the problem, and understand the code that you send.
- Be able to explain your choices in your own words.
- Check that the change works, stays compatible, and breaks nothing else.
- Back up what you claim with something that we can run ourselves.
- Answer the review, and stay with the pull request until it is merged or closed. If you have to
  stop, tell us.

Before you ask for a review, read your own diff as if someone else had written it. Then tell us what
it does and how you know that it works. If you cannot explain a change, we may close it.

## License

TestNG uses the [Apache License 2.0](../LICENSE.txt). When you send us a contribution, it comes under
the same license, unless you say otherwise. That is section 5 of the license. Please send only work
that you have the right to share, whichever tool you used to write it.

# Working with the codebase

## JDK Requirements

**Important:** TestNG is built with **JDK 25**, but the compiled artifacts target **Java 21**.

- **For users**: TestNG can run on Java 21 or higher
- **For contributors**: you need JDK 25 installed to build TestNG

This is because:
1. The Gradle build toolchain uses JDK 25 (`jdkBuildVersion=25` in `gradle.properties`)
2. The publishing plugins (nmcp) require Java 17+
3. The compiled bytecode targets Java 21 (`targetJavaVersion=21` in `gradle.properties`)

To check your Java version, run:
```bash
java -version
```

If you need to install JDK 25, we recommend using [mise](https://mise.jdx.dev/), [SDKMAN!](https://sdkman.io/) or downloading from [Adoptium](https://adoptium.net/).

## List all tasks

After cloning the project, run `./gradlew tasks` to list out all the tasks that are available.

## Importing into IntelliJ

To import the TestNG project into IntelliJ run `./gradlew openIdea`

## Running all tests

To run all the test cases (build the code) run `./gradlew test`

## Running tests that belong to a specific module

* First list the sub-modules that are available in the TestNG codebase by running `./gradlew projects`
* Now you can run tests that belong to any specific module by running `./gradlew :<moduleNameGoesHere>:test`. For e.g., to run tests under the sub-module **testng-asserts** run the command : `./gradlew :testng-asserts:test`

The codebase makes use of [autostyle](https://github.com/autostyle/autostyle) to enforce code formatting and also fixing code formatting.

To check if there are any code formatting/styling issues (it's best to run this before every pull request), run `./gradlew autostyleCheck`

To automatically fix any styling issues run `./gradlew autostyleApply`

**Tip:**

In order to automatically have the formatting applied as and when you commit code, you can do the following:

1. Create a new file under `.git/hooks/pre-commit`
2. Now add the below contents to this file and save it.

```
# run the auto style applying on the code
./gradlew autostyleApply

# store the last exit code in a variable
RESULT=$?

# return the './gradlew autostyleApply' exit code
exit $RESULT
```

This will cause git to trigger the code styling automatically right before commiting your changes locally.

After that you can quickly check if there were any formatting that was applied using `git status`

## Automated refactoring with OpenRewrite

The codebase makes use of [OpenRewrite](https://docs.openrewrite.org/) for automated refactoring.
It is a maintenance tool you run on purpose; it is never part of `check` or `build`, so a normal
build never invokes it.

To see what the recipes would change without touching your working tree, run:

```bash
./gradlew --no-parallel -Dorg.gradle.jvmargs=-Xmx3g rewriteDryRun
```

It writes a patch to `build/reports/rewrite/rewrite.patch`. **Read that patch before applying it** --
recipes are not always semantics-preserving, and at least one had to be dropped from our list because
it silently broke a `NaN` comparison.

To apply the recipes run `rewriteRun`, and then **always** run `autostyleApply` afterwards, as two
separate commands:

```bash
./gradlew --no-parallel -Dorg.gradle.jvmargs=-Xmx3g rewriteRun
./gradlew autostyleApply
```

OpenRewrite does not emit google-java-format output, so Autostyle has to have the last word or
`autostyleCheck` will fail. Do not combine the two into a single Gradle invocation: task ordering
between them is not constrained and Gradle may interleave them.

CI adds `-PfailOnRewriteDryRun=true` to the first command, which then fails when the recipes still
have work to do. The same command reproduces the check locally.

Both options matter:

- `--no-parallel`: in a parallel build, OpenRewrite cannot resolve the classpath of any module, and it
  parses the sources without their types. The build stops with a message when you forget it.
- `-Dorg.gradle.jvmargs=-Xmx3g`: with the types, OpenRewrite needs more than the default heap of the
  Gradle daemon.

Both tasks also fail when a source file does not parse, or when a recipe is not valid.

The active recipes are listed in [`rewrite.yml`](../rewrite.yml) at the root of the repository. It
is a hand-picked list rather than one of OpenRewrite's bundled composite recipes; the file explains
why. If you want to add a recipe, add it there and include the dry-run patch in your pull request.

**Note:** the OpenRewrite tasks are not compatible with Gradle's configuration cache
([rewrite-gradle-plugin#366](https://github.com/openrewrite/rewrite-gradle-plugin/issues/366)). If
you have it enabled, add `--no-configuration-cache` to the commands above.

# Pull request acceptance criteria

This section is the acceptance policy for every pull request. It applies to people and to tools
alike: coding agents apply it before they open a pull request, and review agents verify it before
they approve. Other files link here instead of copying it. Build commands live in the sections
above, in [`AGENTS.md`](../AGENTS.md) and in [`docs/`](../docs/); derive them from there and from
the build itself.

The evidence a pull request needs depends on what it changes. The table names the minimum; a
reviewer can ask for more when the risk is higher.

| Change                        | Required evidence                                                                                 |
|-------------------------------|---------------------------------------------------------------------------------------------------|
| Bug fix                       | A focused test that fails before the fix and passes after it, with the command and the failure    |
| New feature                   | Tests of the documented contract and its important boundaries, and a `CHANGELOG.md` entry         |
| Performance change            | Reproducible base-versus-head measurements, and proof that behavior did not change                |
| Test-only change              | Proof that the new or stricter test detects a representative regression, when that is feasible    |
| Build, CI or dependency       | The check that the change affects, run before and after, and the published pom diff if relevant  |
| Documentation or dead code    | The prose and format checks; no functional test when it adds nothing                              |

## 1. Scope and issue traceability

- Follow [Choosing an issue](#choosing-an-issue) before you implement the change.
- Link the issue when one exists. A typo fix, an automated dependency update or a small
  documentation change needs no issue of its own.
- Use `Fixes #N` only when the pull request resolves all of it.
- Use `Refs #N` for a partial fix, and track the rest in a linked issue.
- Never cite an issue that you did not read, or that does not exist.
- When the change fixes a problem, explain the root cause, not only the symptom. Say how you
  reproduced it.
- Keep the change focused. Send unrelated cleanups, and large mechanical sweeps, in their own pull
  request.

## 2. Regression evidence

- For a bug fix, run the new test against the old code first. Report the command and the failure
  that it printed.
- For a test-only change, show that the test catches a regression when that is feasible: revert
  the fix, or inject a mutation, and show the failure. Otherwise, say why it is not feasible.
- For a feature, cover the expected contract and its edges: empty input, `null`, limits, and
  conflicting settings where they apply.

## 3. Non-regression and assertion quality

- Cover the adjacent behavior that the change can reach: API compatibility, parallel runs,
  `@Factory` instances, lazy initialization and listeners, where they apply.
- Assert exact outcomes: identities, counts and statuses. A file that exists, or a list that is not
  empty, rarely proves the behavior.
- Check that the fixture puts the code in the state that the test claims. A test that claims to
  detect the fixed regression must fail when the fix is reverted. Tests covering unchanged behavior
  may pass both before and after the fix.
- Prefer deterministic synchronization to sleeps and timing thresholds.

## 4. Execution evidence

- A new `testng-core` test class runs only when a suite file lists it: `testng.xml`, or
  `testng-memory.xml` for a test that forks a child JVM. [`AGENTS.md`](../AGENTS.md) gives the task
  and the result directory of each.
- Keep sample and fixture classes apart from the executable tests that run them.
- Confirm from fresh result files that the new tests ran. An up-to-date task reports success
  without running anything.
- Focused tests are the edit loop, not the gate. Before you call a pull request ready, run the
  full-build gate that [`AGENTS.md`](../AGENTS.md#verification) defines.
- Report each check with its real state: passed locally, passed on CI, flaky, failed, or waiting for
  approval to run. Never report a check that did not run as passed.
- A failure in the full build does not prove that the pull request caused it. To call it
  pre-existing, show the same failure on the base branch, or a cause outside the diff that you can
  verify. A failure that nobody has explained blocks the merge, until its cause is known or a
  maintainer accepts a documented exception.

## 5. Performance and compatibility

- Back a performance claim with measurements of the base and the head, made the same way, with the
  command that produced them.
- Check the effect on public and OSGi-exported API, and on binary compatibility.
- Record user-visible changes and intentional behavior changes in `CHANGELOG.md`, under
  `## [Unreleased]`.

## 6. Repository checks

- Follow the formatting, OpenRewrite and build sections above, and the
  [writing style](../docs/WRITING_STYLE.md).
- Take commands and toolchain versions from the build files and the existing documentation. Do not
  hard-code them in a pull request or in a new document.

## 7. Security and confidentiality

- Reproduction steps, logs and test data in a public pull request must not reveal a private
  security advisory, a secret or other sensitive data.
- Report a vulnerability through
  [private vulnerability reporting](https://github.com/testng-team/testng/security/advisories/new),
  not in a public issue or pull request.

## 8. Exceptions

A maintainer can accept a pull request that does not meet a criterion, for a stated reason. For
example, a regression appears only on infrastructure that the author cannot use, or no
representative benchmark can run locally. Record the exception, its reason and the evidence that
replaces it in the pull request. An exception is never silent.

## 9. Review discipline

These rules apply to human reviewers and to review agents.

- Read the linked issue, the current diff, the earlier review threads and the current CI state
  before you comment.
- Do not repeat a finding that is already resolved. Re-check it against the current diff first.
- Cite the code or the test that supports each finding.
- Mark each finding as blocking or as a suggestion.
- Verify that the test actually detects the regression that it claims to cover.
- State the assumptions that you did not verify.
- Do not ask for functional tests on pure documentation changes, or on deletions that do not change
  behavior.

Automated checks cover what a machine can decide: compilation, tests, formatting, OpenRewrite, API
compatibility and prose rules. Review judgment covers the rest: scope, root cause, assertion quality
and whether the evidence matches the claim.
