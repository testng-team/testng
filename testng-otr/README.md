# TestNG Open Test Reporting (experiment)

This module has a TestNG listener that writes [Open Test Reporting][otr] (OTR) files. It is a
prototype for [#3985](https://github.com/testng-team/testng/issues/3985). Its purpose is to find what
the public TestNG API does not give to a structured report, before anyone designs that API.

- It is published to get feedback, from TestNG 8.0.0-beta1. Report what you find on that issue.
- It is not in `testng-bom`, and no other module depends on it.
- The listener, its options, the namespace and the schema can change or go away at any time.
- It uses only public TestNG types and the official OTR library, version 0.3.0.

[MAPPING.md](MAPPING.md) has the findings: how each TestNG feature maps to OTR, what the TestNG API
does not say, and what OTR cannot represent.

[otr]: https://github.com/ota4j-team/open-test-reporting

## Try it

Add `org.testng:testng-otr` to the tests, in the same version as `org.testng:testng`. Give the
version, because `testng-bom` does not have it:

```xml
<dependency>
  <groupId>org.testng</groupId>
  <artifactId>testng-otr</artifactId>
  <version>8.0.0-beta2</version>
  <scope>test</scope>
</dependency>
```

Then register `org.testng.otr.OpenTestReportListener` as any other listener. TestNG never adds it on
its own.

```xml
<suite name="my suite">
  <listeners>
    <listener class-name="org.testng.otr.OpenTestReportListener"/>
  </listeners>
  ...
</suite>
```

`@Listeners(OpenTestReportListener.class)`, `TestNG.addListener` and the listener option of a build
tool work too. The module name is `org.testng.otr`.

| System property | Default | Effect |
|---|---|---|
| `testng.otr.file` | `test-output/open-test-report.xml` | The file to write. The listener replaces a file that exists |
| `testng.otr.parameters` | `false` | `true` writes the values of the parameters. It cuts each value after 500 characters, and adds a mark |

### What the file can disclose

By default, the file has no parameter value, no host name and no user name. It always has the names,
the groups, the descriptions, the `@CustomAttribute` values and the stack traces. An exception message
can hold a secret, and the listener does not look for one.

## What it writes

The listener writes each event when it happens, in the
[event-based format](https://github.com/ota4j-team/open-test-reporting#event-based-format). It keeps
only the nodes that are open. The official converter makes the hierarchical file.

```text
suite                     no standard status
└── <test>                no standard status
    └── class             no standard status
        ├── invocation    one node for each logical invocation, whatever its number of attempts
        └── configuration only a method that failed: ERRORED
```

A retried invocation is one node. This is the second of two parallel rows with the same text, from
[a fixture](src/test/resources/fixtures/identical-parallel-rows.events.xml). It fails, and passes at
its second attempt:

```xml
<e:started id="5" name="test" parentId="3" time="2026-01-01T00:00:05Z">
  <metadata>
    <testng:node id="5" kind="INVOCATION" parentId="3"/>
    <testng:invocation dataProvider="rows" rowIndex="1"/>
  </metadata>
  <sources>...</sources>
</e:started>
<e:reported id="5" time="2026-01-01T00:00:06Z">
  <attachments>
    <testng:attempt number="1" status="FAILURE" retried="true" resultId="..." start="..." end="...">
      <java:throwable type="java.lang.AssertionError" assertionError="true">...</java:throwable>
    </testng:attempt>
  </attachments>
</e:reported>
<e:finished id="5" time="2026-01-01T00:00:07Z">
  <attachments>
    <testng:attempt number="2" status="SUCCESS" retried="false" resultId="..." start="..." end="..."/>
    <testng:outcome status="SUCCESS" history="COMPLETE" attempts="2" recovered="true"/>
  </attachments>
  <result status="SUCCESSFUL"/>
</e:finished>
```

A tool that does not know the `testng` namespace sees one successful test. It does not see a skipped
test, which is how TestNG reports the first attempt.

### The extension

The [`testng` schema](src/main/resources/META-INF/testng-otr/testng-otr-0.1.0.xsd) adds what the
standard schemas cannot say. Each element has its documentation there. Its namespace,
`https://testng.org/otr/experimental/0.1.0`, has the version. No server has the schema: the jar has
it, with a [catalog](src/main/resources/META-INF/testng-otr/catalog.xml) for the official validator.

### When the report does not know

`history="UNAVAILABLE"` means that TestNG did not let the listener link the attempts. The number of
attempts is then absent. It is never written as 1. See [the limits](#known-limits).

## Structure of the code

| Class | Role |
|---|---|
| `OpenTestReportListener` | Receives the calls of TestNG. Reads what can run code of the user, then takes the lock |
| `RunReport` | Keeps the tree of open nodes, and decides what each event contains |
| `Invocation` | Links the attempts of a logical invocation |
| `ReportWriter` | Wraps the official writer. The first error ends the report, and not the run. The listener then reads nothing more |
| `ExtensionElement` | Writes the elements that the official library has no factory for |

An error of the report never changes a result or the exit code. The listener logs one warning through
SLF4J, so a project without an SLF4J binding does not see it.

## Check a report without a network

`DefaultValidator` of `open-test-reporting-tooling-core` has the standard schemas. Give it the catalog
of this module for the extension. **Without the catalog, the validator looks for the schema on the
network.** When it finds none, it ignores the extension and accepts the file.

```java
URI catalog = getClass().getResource("/META-INF/testng-otr/catalog.xml").toURI();
ValidationResult result = new DefaultValidator(catalog).validate(events);
new DefaultConverter().convert(events, hierarchy);
```

The tests of this module do the same for every report that they read, and fail when the validator asks
for a connection. The
[fixtures](src/test/resources/fixtures) are reports that other tools can use without TestNG.

## Known limits

- **The link between attempts is a deduction.** The listener uses the method object and the index of
  the row. TestNG does not document that this works (#3659).
- **Some retries have no known history.** TestNG gives a result without its row index when a
  configuration method fails before the retry of a row. It does the same when the data provider fails
  for the retry. The report then has two nodes, and both say `UNAVAILABLE`. Later invocations of that method say `UNAVAILABLE` too, because one of them could be the retry.
- **The policy of a pooled method is not complete.** With a `threadPoolSize`, TestNG does not give the
  original `invocationCount`, and the listener cannot see that it is missing. So `testng:policy` without
  `invocationCount` does not mean one invocation (#3981).
- **The limit of 500 characters is for the file, and not for the memory.** The listener makes the whole
  text of a parameter first. It also makes the whole stack trace, and writes all of it. A very large value
  can use a lot of memory (#3406, #3976).
- **Memory-friendly mode has no history.** With `-Dtestng.memory.friendly=true`, each result has a
  new method object. So each attempt gets its own node, with `UNAVAILABLE`.
- **A JVM that stops leaves an incomplete file.** It has all the events until then, but the root
  element is open. The validator and the converter refuse it.
- **A file from an earlier run can stay.** When the listener cannot open the file, it cannot remove it
  either. The warning in the log says so. Delete the file before the run when a tool reads it after.
- **One file for each JVM.** When a build tool starts several JVMs, give each one its own file. Nothing
  merges them. `testng:run` has a random id that a merge can use.
- **The ids change from one run to the next.** Do not use them to compare runs.
- Reporter output, attachments and steps are not in the report.
