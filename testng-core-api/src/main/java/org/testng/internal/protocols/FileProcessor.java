package org.testng.internal.protocols;

import java.net.URL;
import java.util.List;

class FileProcessor extends Processor {

  @Override
  public List<String> process(Input input, URL url) {
    return findClassesInDirPackage(
        input.getPackageWithoutWildCards(),
        input.getIncluded(),
        input.getExcluded(),
        decodeFile(url),
        input.isRecursive());
  }
}
