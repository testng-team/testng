package org.testng.internal.protocols;

import java.io.IOException;
import java.lang.reflect.InvocationTargetException;
import java.net.URL;
import java.net.URLConnection;
import java.util.List;
import org.jspecify.annotations.Nullable;
import org.testng.internal.UrlUtils;

class BundledResourceProcessor extends Processor {
  @Override
  public List<String> process(Input input, URL url) {
    URL fileUrl = fileUrl(url);
    if (fileUrl == null) {
      return List.of();
    }
    return findClassesInDirPackage(
        input.getPackageWithoutWildCards(),
        input.getIncluded(),
        input.getExcluded(),
        // Equinox makes this URL with File.toURL().
        UrlUtils.toPathWithoutEscapes(fileUrl),
        input.isRecursive());
  }

  /** Returns the URL of the file, or {@code null} when this is not a file of an Eclipse bundle. */
  private static @Nullable URL fileUrl(URL url) {
    try {
      // org.eclipse.osgi.storage.url.BundleURLConnection
      URLConnection connection = url.openConnection();
      return (URL) connection.getClass().getDeclaredMethod("getFileURL").invoke(connection);
    } catch (NoSuchMethodException | IllegalAccessException e) {
      // Another OSGi framework.
      return null;
    } catch (IOException | InvocationTargetException e) {
      throw new UnhandledIOException("Could not read the bundle resource " + url, e);
    }
  }
}
