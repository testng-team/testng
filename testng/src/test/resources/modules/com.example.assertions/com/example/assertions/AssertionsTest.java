package com.example.assertions;

import org.testng.annotations.Test;
import org.testng.asserts.Assert;
import org.testng.asserts.SoftAssert;

public class AssertionsTest {

  @Test
  public void assertionsResolve() {
    Assert.assertEquals(1 + 1, 2);
    Assert.assertThrows(AssertionError.class, () -> Assert.assertEquals(1, 2));
    SoftAssert soft = new SoftAssert();
    soft.assertTrue(true);
    soft.assertAll();
    System.out.println("ASSERTED WITH " + Assert.class.getModule().getName());
  }
}
