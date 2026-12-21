package org.testng.concurrency.rejected;

import org.testng.annotations.Test;

/**
 * {@link LockedBeforeClassSample} with a hundred more methods of the same instance. The pool
 * rejects each of them while the {@code @BeforeClass} method holds the lock of the instance.
 */
public class LockedBatchSample extends LockedBeforeClassSample {

  static final int REJECTED = 100;

  @Test(priority = 1)
  public void r000() {}

  @Test(priority = 1)
  public void r001() {}

  @Test(priority = 1)
  public void r002() {}

  @Test(priority = 1)
  public void r003() {}

  @Test(priority = 1)
  public void r004() {}

  @Test(priority = 1)
  public void r005() {}

  @Test(priority = 1)
  public void r006() {}

  @Test(priority = 1)
  public void r007() {}

  @Test(priority = 1)
  public void r008() {}

  @Test(priority = 1)
  public void r009() {}

  @Test(priority = 1)
  public void r010() {}

  @Test(priority = 1)
  public void r011() {}

  @Test(priority = 1)
  public void r012() {}

  @Test(priority = 1)
  public void r013() {}

  @Test(priority = 1)
  public void r014() {}

  @Test(priority = 1)
  public void r015() {}

  @Test(priority = 1)
  public void r016() {}

  @Test(priority = 1)
  public void r017() {}

  @Test(priority = 1)
  public void r018() {}

  @Test(priority = 1)
  public void r019() {}

  @Test(priority = 1)
  public void r020() {}

  @Test(priority = 1)
  public void r021() {}

  @Test(priority = 1)
  public void r022() {}

  @Test(priority = 1)
  public void r023() {}

  @Test(priority = 1)
  public void r024() {}

  @Test(priority = 1)
  public void r025() {}

  @Test(priority = 1)
  public void r026() {}

  @Test(priority = 1)
  public void r027() {}

  @Test(priority = 1)
  public void r028() {}

  @Test(priority = 1)
  public void r029() {}

  @Test(priority = 1)
  public void r030() {}

  @Test(priority = 1)
  public void r031() {}

  @Test(priority = 1)
  public void r032() {}

  @Test(priority = 1)
  public void r033() {}

  @Test(priority = 1)
  public void r034() {}

  @Test(priority = 1)
  public void r035() {}

  @Test(priority = 1)
  public void r036() {}

  @Test(priority = 1)
  public void r037() {}

  @Test(priority = 1)
  public void r038() {}

  @Test(priority = 1)
  public void r039() {}

  @Test(priority = 1)
  public void r040() {}

  @Test(priority = 1)
  public void r041() {}

  @Test(priority = 1)
  public void r042() {}

  @Test(priority = 1)
  public void r043() {}

  @Test(priority = 1)
  public void r044() {}

  @Test(priority = 1)
  public void r045() {}

  @Test(priority = 1)
  public void r046() {}

  @Test(priority = 1)
  public void r047() {}

  @Test(priority = 1)
  public void r048() {}

  @Test(priority = 1)
  public void r049() {}

  @Test(priority = 1)
  public void r050() {}

  @Test(priority = 1)
  public void r051() {}

  @Test(priority = 1)
  public void r052() {}

  @Test(priority = 1)
  public void r053() {}

  @Test(priority = 1)
  public void r054() {}

  @Test(priority = 1)
  public void r055() {}

  @Test(priority = 1)
  public void r056() {}

  @Test(priority = 1)
  public void r057() {}

  @Test(priority = 1)
  public void r058() {}

  @Test(priority = 1)
  public void r059() {}

  @Test(priority = 1)
  public void r060() {}

  @Test(priority = 1)
  public void r061() {}

  @Test(priority = 1)
  public void r062() {}

  @Test(priority = 1)
  public void r063() {}

  @Test(priority = 1)
  public void r064() {}

  @Test(priority = 1)
  public void r065() {}

  @Test(priority = 1)
  public void r066() {}

  @Test(priority = 1)
  public void r067() {}

  @Test(priority = 1)
  public void r068() {}

  @Test(priority = 1)
  public void r069() {}

  @Test(priority = 1)
  public void r070() {}

  @Test(priority = 1)
  public void r071() {}

  @Test(priority = 1)
  public void r072() {}

  @Test(priority = 1)
  public void r073() {}

  @Test(priority = 1)
  public void r074() {}

  @Test(priority = 1)
  public void r075() {}

  @Test(priority = 1)
  public void r076() {}

  @Test(priority = 1)
  public void r077() {}

  @Test(priority = 1)
  public void r078() {}

  @Test(priority = 1)
  public void r079() {}

  @Test(priority = 1)
  public void r080() {}

  @Test(priority = 1)
  public void r081() {}

  @Test(priority = 1)
  public void r082() {}

  @Test(priority = 1)
  public void r083() {}

  @Test(priority = 1)
  public void r084() {}

  @Test(priority = 1)
  public void r085() {}

  @Test(priority = 1)
  public void r086() {}

  @Test(priority = 1)
  public void r087() {}

  @Test(priority = 1)
  public void r088() {}

  @Test(priority = 1)
  public void r089() {}

  @Test(priority = 1)
  public void r090() {}

  @Test(priority = 1)
  public void r091() {}

  @Test(priority = 1)
  public void r092() {}

  @Test(priority = 1)
  public void r093() {}

  @Test(priority = 1)
  public void r094() {}

  @Test(priority = 1)
  public void r095() {}

  @Test(priority = 1)
  public void r096() {}

  @Test(priority = 1)
  public void r097() {}

  @Test(priority = 1)
  public void r098() {}

  @Test(priority = 1)
  public void r099() {}
}
