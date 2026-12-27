# Conformance fixtures

These are reports of real TestNG runs, for tools that read Open Test Reporting files. They need no
TestNG and no JVM.

- `<name>.events.xml` is what the listener writes.
- `<name>.hierarchy.xml` is what the official converter 0.3.0 makes from it.
- The [extension schema and its catalog](../../../main/resources/META-INF/testng-otr) check both.

`FixturesTest` runs each sample again and fails when a file is not what the listener writes. It
replaces the times, the random ids, the infrastructure, and the lines of a stack trace that are not in
the samples. The order of the events is the real one.

The table counts the nodes that are not containers. A failed configuration method is such a node.

| Fixture | Standard statuses | What a tool must keep |
|---|---|---|
| `first-attempt-success` | 1 `SUCCESSFUL` | One attempt, `recovered="false"`. Groups are tags |
| `outcomes` | 1 `SUCCESSFUL`, 2 `FAILED`, 2 `SKIPPED` | Only one of the skips has a cause |
| `configuration-failure` | 1 `ERRORED`, 2 `SKIPPED` | No test failed. Both skips name the configuration method |
| `parameters-and-factory` | 4 `SUCCESSFUL` | `factoryIndex` and `rowIndex` identify each node |
| `retries` | 1 `SUCCESSFUL`, 1 `FAILED` | Two invocations, four attempts, one recovery, no skip |
| `identical-parallel-rows` | 2 `SUCCESSFUL` | Two invocations, three attempts, one recovery, no skip |
| `success-percentage` | 2 `SUCCESSFUL`, 2 `FAILED` | TestNG accepts the two failures: see `testng:policy` |
| `unknown-history` | 1 `ERRORED`, 1 `SKIPPED`, 1 without a result | `UNAVAILABLE` is not one attempt |

In `identical-parallel-rows`, nothing but `rowIndex` tells the two rows apart. The names, the source and
the text of the parameters are the same. The two rows run at the same time.

To write the files again, run this command and read the diff:

```bash
UPDATE_OTR_FIXTURES=true ./gradlew :testng-otr:test --tests '*FixturesTest*'
```
