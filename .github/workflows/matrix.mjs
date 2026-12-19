// The script generates a random subset of valid jdk, os, timezone, and other axes.
// You can preview the results by running "node matrix.mjs"
// Run "node matrix.mjs --coverage" to print pairwise coverage instead of the matrix.
// See https://github.com/vlsi/github-actions-random-matrix
import { appendFileSync } from 'fs';
import { EOL } from 'os';
import { createGitHubMatrixBuilder } from '@vlsi/github-actions-random-matrix/github';
const { matrix, random } = createGitHubMatrixBuilder();

matrix.addAxis({
  name: 'java_distribution',
  values: [
    {value: 'corretto', vendor: 'amazon', weight: 1},
    {value: 'liberica', vendor: 'bellsoft', weight: 1},
    // Microsoft Build of OpenJDK publishes LTS releases only
    // See https://learn.microsoft.com/java/openjdk/download
    {value: 'microsoft', vendor: 'microsoft', ltsOnly: true, weight: 1},
    {value: 'oracle', vendor: 'oracle', weight: 1},
    // There are issues running Semeru JDK with Gradle 8.5
    // See https://github.com/gradle/gradle/issues/27273
    // {value: 'semeru', vendor: 'ibm', weight: 4},
    {value: 'temurin', vendor: 'eclipse', weight: 1},
    {value: 'zulu', vendor: 'azul', weight: 1},
  ]
});

// LTS releases: the only versions an ltsOnly distribution publishes
const ltsJava = ['11', '17', '21', '25'];
// GA feature releases that are not LTS
const nonLtsJava = ['26', '27'];
// Early-access JDKs (not yet released). Verify they are downloadable before adding.
const eaJava = ['28', '29'];
matrix.addAxis({
  name: 'java_version',
  // Strings allow versions like 18-ea
  values: [
    ...ltsJava,
    ...nonLtsJava,
    ...eaJava,
  ]
});

matrix.addAxis({
  name: 'tz',
  values: [
    'America/New_York',
    'Pacific/Chatham',
    'UTC'
  ]
});
matrix.addAxis({
  name: 'os',
  title: x => x.replace('-latest', ''),
  values: [
    'ubuntu-latest',
    'windows-latest',
    'macos-latest'
  ]
});
matrix.addAxis({
  name: 'hash',
  values: [
    {value: 'regular', title: '', weight: 42},
    {value: 'same', title: 'same hashcode', weight: 1}
  ]
});
matrix.addAxis({
  name: 'locale',
  title: x => x.language + '_' + x.country,
  values: [
    {language: 'de', country: 'DE'},
    {language: 'fr', country: 'FR'},
    {language: 'ru', country: 'RU'},
    {language: 'tr', country: 'TR'},
  ]
});

matrix.setNamePattern(['java_version', 'java_distribution', 'hash', 'os', 'tz', 'locale']);

// EA JDKs are only published on jdk.java.net (the "oracle" distribution here)
matrix.imply({java_version: eaJava}, {java_distribution: {value: 'oracle'}});
// Oracle JDK is only supported for JDK 21 and later
matrix.imply({java_distribution: {value: 'oracle'}}, {java_version: v => eaJava.includes(v) || v >= 21});
// Some vendors publish LTS releases only, so they must never be paired with a non-LTS version
matrix.imply({java_distribution: {ltsOnly: true}}, {java_version: ltsJava});
// Semeru uses OpenJ9 jit which has no option for making hash codes the same
// See https://github.com/eclipse-openj9/openj9/issues/17309
matrix.exclude({java_distribution: {value: 'semeru'}, hash: {value: 'same'}});

// Drive the whole matrix from one batch of requirements. generateRows guarantees a row for
// each entry, packs them into as few jobs as it can, and spends the rest of the MATRIX_JOBS
// budget on pairwise coverage. Unlike a sequence of generateRow() calls, the job count is
// exactly MATRIX_JOBS and the result no longer depends on the order of the list.
const include = matrix.generateRows(Number(process.env.MATRIX_JOBS || 5), {
  require: [
    // Ensure at least one job with "same" hashcode exists
    {hash: {value: 'same'}},
    // Ensure at least one windows and at least one linux job is present
    // (macos is almost the same as linux, so it is left to the random fill)
    {os: 'windows-latest'},
    {os: 'ubuntu-latest'},
    // Ensure every Java version under test gets at least one job
    ...matrix.allAxisValues('java_version'),
  ],
});
if (include.length === 0) {
  throw new Error('Matrix list is empty');
}
include.sort((a, b) => a.name.localeCompare(b.name, undefined, {numeric: true}));
include.forEach(v => {
  // Pass locale via Gradle arguments in case it won't be inherited from _JAVA_OPTIONS
  // In fact, _JAVA_OPTIONS is non-standard and might be ignored by some JVMs
  let gradleArgs = [
    `-Duser.country=${v.locale.country}`,
    `-Duser.language=${v.locale.language}`,
  ];
  v.extraGradleArgs = gradleArgs.join(' ');
});
include.forEach(v => {
  let jvmArgs = [];
  if (v.hash.value === 'same') {
    jvmArgs.push('-XX:+UnlockExperimentalVMOptions', '-XX:hashCode=2');
  }
  // Gradle does not work in tr_TR locale, so pass locale to test only: https://github.com/gradle/gradle/issues/17361
  jvmArgs.push(`-Duser.country=${v.locale.country}`);
  jvmArgs.push(`-Duser.language=${v.locale.language}`);
  v.java_vendor = v.java_distribution.vendor;
  v.java_distribution = v.java_distribution.value;
  // An EA row installs its test JDK from Oracle OpenJDK (jdk.java.net) with the "<feature>-ea"
  // syntax of setup-java. Gradle still selects it as vendor "oracle": its java.vendor is Oracle.
  v.ea_java_version = eaJava.includes(v.java_version) ? `${v.java_version}-ea` : '';
  v.non_ea_java_version = eaJava.includes(v.java_version) ? '' : v.java_version;
  if (v.java_distribution !== 'semeru' && random() > 0.5) {
    // The following options randomize instruction selection in JIT compiler
    // so it might reveal missing synchronization in TestNG code
    v.name += ', stress JIT';
    v.testDisableCaching = 'JIT randomization should not be cached';
    jvmArgs.push('-XX:+UnlockDiagnosticVMOptions');
    // Randomize instruction scheduling in GCM
    // share/opto/c2_globals.hpp
    jvmArgs.push('-XX:+StressGCM');
    // Randomize instruction scheduling in LCM
    // share/opto/c2_globals.hpp
    jvmArgs.push('-XX:+StressLCM');
    if (v.java_version >= 16) {
      // Randomize worklist traversal in IGVN
      // share/opto/c2_globals.hpp
      jvmArgs.push('-XX:+StressIGVN');
    }
    if (v.java_version >= 17) {
      // Randomize worklist traversal in CCP
      // share/opto/c2_globals.hpp
      jvmArgs.push('-XX:+StressCCP');
    }
  }
  v.testExtraJvmArgs = jvmArgs.join(' ');
  delete v.hash;
});

if (process.argv.includes('--coverage')) {
  const coverage = matrix.pairCoverageReport();
  console.log(`Pair coverage: ${coverage.covered}/${coverage.total} (${coverage.percentage}%), weight coverage ${coverage.weightPercentage}%`);
} else {
  console.log(include);
  let filePath = process.env['GITHUB_OUTPUT'] || '';
  if (filePath) {
    appendFileSync(filePath, `matrix<<MATRIX_BODY${EOL}${JSON.stringify({include})}${EOL}MATRIX_BODY${EOL}`, {
      encoding: 'utf8'
    });
  }
}
