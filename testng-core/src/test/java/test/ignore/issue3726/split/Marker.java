package test.ignore.issue3726.split;

/**
 * A class of the class loader of the TestNG tests in the package that the isolated loader of the
 * GITHUB-3726 regression also defines. Loading this class makes that loader hold a {@code Package}
 * with the same name as the package of the isolated loader, and this loader has no annotated {@code
 * package-info} for it.
 */
public class Marker {}
