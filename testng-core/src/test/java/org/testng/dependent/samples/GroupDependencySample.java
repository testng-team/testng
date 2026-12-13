package org.testng.dependent.samples;

import org.testng.annotations.DataProvider;
import org.testng.annotations.Factory;
import org.testng.annotations.Test;

public class GroupDependencySample {
  public final String name;

  @DataProvider
  public static Object[][] names() {
    return new Object[][] {{"a"}, {"b"}};
  }

  @Factory(dataProvider = "names")
  public GroupDependencySample(String name) {
    this.name = name;
  }

  @Test(groups = "prepare")
  public void prepare() {}

  @Test(groups = "execute", dependsOnGroups = "prepare")
  public void execute() {}

  @Test(dependsOnGroups = "prepare|execute")
  public void finish() {}
}
