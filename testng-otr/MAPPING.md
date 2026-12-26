# From TestNG to Open Test Reporting

These are the findings of the [prototype](README.md) for
[#3985](https://github.com/testng-team/testng/issues/3985). They describe TestNG 8.0 and Open Test
Reporting (OTR) 0.3.0. They are requirements for a design, and not a design.

In the *Support* column:

- **Standard**: the core or java schema of OTR has it.
- **Extension**: only the experimental `testng` namespace has it.
- **None**: the report does not have it.

## Mapping

### Structure and identity

| TestNG feature | API or event | In the report | Support | Missing from the API | Workaround | Issue | What a future API needs |
|---|---|---|---|---|---|---|---|
| Suite, `<test>`, class | `ISuiteListener`, `ITestListener.onStart/onFinish(ITestContext)` | Nested nodes. `testng:node kind` | Standard nodes, extension for the kind | An event for the start and the end of a class of a `<test>`. `IClassListener` gives no `ITestContext` as an argument | The class node starts with its first result and ends with the `<test>` | #3661 | A start and an end for each container, with its parent |
| Logical invocation | None | One node | Standard | An id. `ITestResult.id()` is the id of one attempt | The method object and `getParameterIndex()` | #3659 | An invocation id that all the attempts share |
| Rediscovery in another run | None | None | None | A stable id for a definition and for an invocation | None. The ids are counters | #3659 | A stable id, or a rule that says when there is none |
| Data provider row | `ITestResult.getParameterIndex()` | `testng:invocation rowIndex` | Extension | The method has no documentation. It is -1 for some results of a real row | The node has no `rowIndex` | #3659 | A documented index on every result of a row |
| Factory instance | `ITestResult.getFactoryInstance()` | `testng:invocation factoryIndex` | Extension | Nothing for this use | | #3659 | Keep it |
| `invocationCount`, `threadPoolSize` | `ITestNGMethod.getInvocationCount()` | One node for each invocation. `testng:policy` | Extension for the count | The index of the invocation. `getCurrentInvocationCount()` is a counter that threads share | The nodes have no index | #3659 | An invocation index on the result |
| Memory-friendly mode | `testng.memory.friendly` | `history="UNAVAILABLE"` | Extension | Each result has a new method object. The API does not say that the mode is on | The listener reads the system property | #3659 | An identity that does not need the method object |

### Attempts and outcomes

| TestNG feature | API or event | In the report | Support | Missing from the API | Workaround | Issue | What a future API needs |
|---|---|---|---|---|---|---|---|
| Attempt | `onTestStart` and an end event for each one | `testng:attempt` in a `reported` or `finished` event | Extension. OTR has no attempt (OTR [#1][o1], [#62][o62]) | An attempt number, and a link to the previous attempt | Count the results with the same key | #3981 | Invocation id and attempt number on each result |
| Failed attempt that is retried | `onTestSkipped`, `ITestResult.wasRetried()` | `status="FAILURE" retried="true"` | Extension | The status is `SKIP`. The first status is gone | Only a failed attempt is retried, so the listener writes `FAILURE` | #3981 | The status of the attempt before the retry |
| Recovered or flaky invocation | None | Standard `SUCCESSFUL`, and `testng:outcome recovered="true"` | Extension (OTR [#62][o62]) | A summary of the invocation | Count the attempts | #3981 | An outcome for the logical invocation |
| Exhausted retries | The last result has the status `FAILURE` | Standard `FAILED`, `attempts` | Standard and extension | Nothing tells that no attempt is left | The last result has `wasRetried() == false` | #3981 | The same outcome |
| History that is not known | None | `history="UNAVAILABLE"`, no `attempts` | Extension | TestNG reports a retry that did not run without its row | Two nodes that both say that the history is not known | #3659, #3981 | An identity on each result, also when the method did not run |
| Pass, fail | `onTestSuccess`, `onTestFailure` | `SUCCESSFUL`, `FAILED` | Standard | Nothing | | | |
| Success percentage | `onTestFailedButWithinSuccessPercentage` | Standard `FAILED`, `testng:outcome status`, `testng:policy` | Extension for the tolerance (OTR [#224][o224]) | The original `invocationCount` of a method on a pool. Each invocation has a copy of the method whose count is 1, and nothing tells that it is a copy | None. `testng:policy` then has the percentage without the count, so it is not complete | #3981 | The original policy on each result, apart from the outcome |
| Expected exception | None on `ITestNGMethod` | `SUCCESSFUL`, `passedWithThrowable` | Extension (OTR [#224][o224]) | The expectation. A passed result holds the exception, and nothing says why | Write the class of the exception | #3275 | The expected exceptions in the definition |
| Time-out | `ITestResult.wasFailureDueToTimeout` | `FAILED`, `timedOut="true"` | Extension | The final result can be a new object, without a start event | Look for the open node with the same key | #3661 | One end event for each start event, with one id |
| Attempt without an end | None | `ABORTED` with a `reason` | Standard | An event for a stopped invocation | Close the node with its `<test>` | #3661 | An end event for each invocation |

### Skips and configuration

| TestNG feature | API or event | In the report | Support | Missing from the API | Workaround | Issue | What a future API needs |
|---|---|---|---|---|---|---|---|
| Skip in the test body, or a test that never ran | `onTestSkipped` for both | `SKIPPED` | Standard status | Whether the body ran | None. The report does not say | #3661, #3981 | A reason for the skip |
| Skip because of another method | `ITestResult.getSkipCausedBy()` | `testng:outcome/skipCause` | Extension | It gives methods, and not the results that failed. So the row or the instance is not known | Write the name of the method | #3661 | The ids of the results that caused the skip |
| Failed configuration method | `IConfigurationListener.onConfigurationFailure` | A node with `ERRORED` | Standard status, extension for its type | A type for the kind of the configuration method | Ten boolean getters | #3661 | One type value, and the scope of the method |
| Passed or skipped configuration method | `onConfigurationSuccess`, `onConfigurationSkip` | Counts in `testng:configurations` | Extension | Nothing | | | |

### Metadata

| TestNG feature | API or event | In the report | Support | Missing from the API | Workaround | Issue | What a future API needs |
|---|---|---|---|---|---|---|---|
| Groups | `ITestNGMethod.getGroups()` | `tags` | Standard | An order | Sort them | #3988 | Nothing more |
| Description | `ITestNGMethod.getDescription()` | `testng:invocation description` | Extension | Nothing | | #3988 | |
| Requirement, acceptance criterion | `@CustomAttribute`, `ITestNGMethod.getAttributes()` | `testng:attribute` with its values | Extension (OTR [#96][o96]) | A meaning for the names. Any text is allowed | Write the names and the values as they are | #3988 | Names with a namespace, and references with a type |
| Parameter values | `ITestResult.getParameters()` | `data` entries, only with an option | Standard | The names of the parameters. A mark for a secret value. A text of a limited size | Off by default. `parameter 0`, `parameter 1` | #3406, #3976 | Names, and a safe text of a limited size that hides secrets |
| Source | `getRealClass()`, `getMethodName()`, `getParameterTypes()` | `java:classSource`, `java:methodSource` | Standard | Nothing | | | |
| Exception | `ITestResult.getThrowable()` | `java:throwable` | Standard | A text of a limited size | None. The whole stack trace is in memory, and in the file | #3406, #3976 | A bounded, safe text of an exception |
| Retry policy | `ITestNGMethod.getRetryAnalyzerClass()` | None | None | Whether the method has an analyzer, and its limit. `getRetryAnalyzerClass()` gives an internal class when there is none, and `getRetryAnalyzer(result)` can create the analyzer | The report has only what happened | #3981 | The policy as a value, such as a limit |

### The run

| TestNG feature | API or event | In the report | Support | Missing from the API | Workaround | Issue | What a future API needs |
|---|---|---|---|---|---|---|---|
| Start and end of the run | `IExecutionListener` | The document | Standard | The output directory. A promise that the end comes | A system property. The file stays open when the end does not come | #3985 | The output directory, and an end that always comes |
| Several JVMs | None | `testng:run id` | Extension (OTR [#910][o910]) | An id for the run and for the fork | A random id for each file | #3985 | An id that the build tool can give |
| Error of a report | None | None | None | A channel for an error that is not a test error | One warning in the log | #3985 | A documented place for the errors of the reporters |

## The target contract

Two parallel rows have the same name and the same text. Only one needs a retry. The report must have
two passed invocations, three attempts, one recovery and no skipped test.

The public API can give this today, but does not promise it. The index of the row is the only
difference that a listener can see, and its method has no documentation. `ConformanceTest` checks the
contract with two rows, and with 60 rows that need zero, one or two retries.

The contract fails in these cases, and each has a test:

- a configuration method fails before the retry of a row
- the data provider fails when TestNG asks for the row again
- memory-friendly mode is on

The report then says `UNAVAILABLE`. In the first two cases, it says so for the invocation that failed and
for each later invocation of the same method. A later invocation can have the same row as the retry that
never came, and nothing tells them apart.

## How Allure reads the fixtures

The official tools accept the files. That does not show how another tool reads what is specific to
TestNG. So each fixture went through `allure generate`, version 3.34.1, in both formats. The two formats
gave the same counts.

| Fixture | What the report must say | What Allure says | Same |
|---|---|---|---|
| `first-attempt-success` | 1 passed | 1 passed | Yes |
| `outcomes` | 1 passed, 2 failed, 2 skipped | 1 passed, 2 failed, 2 skipped | Yes |
| `configuration-failure` | No failed test, 2 skipped, 1 configuration failure | 2 skipped, 1 broken. The configuration method counts as a test | Partly |
| `retries` | 1 recovered, 1 failed after two attempts | 1 passed, 1 failed. No retry, and nothing is flaky | Partly |
| `parameters-and-factory` | 4 passed | 2 passed. The two rows of an instance look like retries of one test | **No** |
| `identical-parallel-rows` | 2 passed, 1 recovered | 1 passed with 1 retry. The retry is the other row, and the real one is absent | **No** |
| `success-percentage` | 2 passed, 2 tolerated failures | 1 passed with 3 retries. No failure is in the counts | **No** |
| `unknown-history` | 1 skipped, 1 without a result, 1 configuration failure | 1 skipped with 1 retry, 1 broken | **No** |

There are two causes, and this module works around neither of them:

- Allure ignores the `testng` namespace. So it cannot show an attempt or a recovery.
- Allure identifies a test by its names and its source. It ignores `rowIndex`, the `data` element and the
  id of the event. So invocations with the same names become retries of one test.

A name that differs for each invocation would hide the second cause, but a name is not an identity
(#3659). The final format needs a standard identity for an invocation, and a standard attempt. This check
belongs to #4001. No other tool has read the files yet, Jenkins included.

## Limits of the format

These are limits of OTR 0.3.0, and not of TestNG. This prototype opened no issue upstream. The second
column is what TestNG could propose after a maintainer agrees.

| Limit | Possible contribution | OTR issue |
|---|---|---|
| No attempt, no flaky or recovered outcome | Show `testng:attempt` and `testng:outcome` as a use case | [#1][o1], [#62][o62] |
| Five statuses, without a definition of each. No expected failure and no tolerated failure | Ask for definitions, and for the policy and the outcome as two values | [#224][o224] |
| No identity for an invocation that a reader must use. Allure merges two invocations with the same names | A standard identity, apart from the name | |
| No kind for a node. Readers guess that a node without a child is a test. So an empty suite and a failed configuration method can count as tests | A standard attribute that says what a node is | |
| The conversion drops the ids of the events | Keep the ids in the hierarchical schema. `testng:node` could then go away | |
| No rule to merge the files of several JVMs | An id for the run | [#910][o910] |
| No place for a requirement or for other metadata, except a tag | A metadata element with a namespace | [#96][o96] |
| A file without its end is not XML, so no tool reads it | A mode of the converter that accepts it | |
| The validator looks for an unknown schema on the network, and accepts the file when it finds none | An option to refuse a schema that no catalog names | |
| The HTML report needs a duration. A node that never finished has none | Accept a node without a duration | |
| `CoreFactory.data(LocalDateTime)` writes a time without a zone. It also leaves out the seconds when they are zero, and the schema then refuses the file | Take an `Instant`, as the events do | |
| `java:throwable` prints the stack trace while the writer holds its lock | A factory that takes a text | |

A converter from OTR to JUnit XML is the subject of OTR [#867][o867]. This prototype does not need it,
because the JUnit reports of TestNG do not change.

[o1]: https://github.com/ota4j-team/open-test-reporting/issues/1
[o62]: https://github.com/ota4j-team/open-test-reporting/issues/62
[o96]: https://github.com/ota4j-team/open-test-reporting/issues/96
[o224]: https://github.com/ota4j-team/open-test-reporting/issues/224
[o867]: https://github.com/ota4j-team/open-test-reporting/issues/867
[o910]: https://github.com/ota4j-team/open-test-reporting/issues/910
