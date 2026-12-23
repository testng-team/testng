package org.testng.internal.protocols;

import java.net.URL;
import java.util.List;
import org.testng.internal.UrlUtils;

class FileProcessor extends Processor {

  @Override
  public List<String> process(Input input, URL url) {
    return findClassesInDirPackage(
        input.getPackageWithoutWildCards(),
        input.getIncluded(),
        input.getExcluded(),
        UrlUtils.toPath(url),
        input.isRecursive());
  }
}
