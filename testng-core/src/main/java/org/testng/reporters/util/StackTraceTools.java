package org.testng.reporters.util;

import org.jspecify.annotations.Nullable;
import org.testng.ITestNGMethod;
import org.testng.internal.ConstructorOrMethod;
import org.testng.internal.Utils;

/**
 * Finds the frame of a test method in a stack trace, and the frames below it. A frame matches the
 * name of the test class or the name of the class that declares the method, so a test method that
 * the test class inherits is found as well (GITHUB-3868).
 *
 * @author Paul Mendelson
 * @since 5.3
 * @version $Revision: 173 $
 */
public final class StackTraceTools {
  private StackTraceTools() {
    // No instances.
  }

  /**
   * Finds the frame of a test method. A frame matches when it has the name of the test class, or
   * the name of the class that declares the method, and the name of the method. When more than one
   * frame matches, it takes the one with the highest index, which is the frame nearest the bottom
   * of the stack.
   *
   * @param stack the stack trace. Index 0 is the top of the stack.
   * @param method the test method.
   * @return the index of the frame. When no frame matches, the index of the last frame, which is -1
   *     for an empty stack. When {@code stack} or {@code method} is {@code null}, -1.
   */
  public static int getTestRoot(
      StackTraceElement @Nullable [] stack, @Nullable ITestNGMethod method) {
    if (stack == null || method == null) {
      return -1;
    }
    String cname = Utils.requireTestClassOf(method).getName();
    // The frame of an inherited test method carries the name of the class that
    // declares the method, not the name of the test class that inherits it.
    ConstructorOrMethod constructorOrMethod = method.getConstructorOrMethod();
    String declaringClassName =
        constructorOrMethod == null ? null : constructorOrMethod.getDeclaringClass().getName();
    for (int x = stack.length - 1; x >= 0; x--) {
      String frameClassName = stack[x].getClassName();
      if ((cname.equals(frameClassName) || frameClassName.equals(declaringClassName))
          && method.getMethodName().equals(stack[x].getMethodName())) {
        return x;
      }
    }
    return stack.length - 1;
  }

  /**
   * Returns the frame of a test method and the frames below it. Those are the frames of the code
   * that called the test method. {@link #getTestRoot} decides which frame is the frame of the
   * method.
   *
   * @param stack the stack trace.
   * @param method the test method.
   * @return a new array with the frames, from the frame of the method to the end of the stack. When
   *     no frame matches, only the last frame. When {@code stack} or {@code method} is {@code
   *     null}, or the stack is empty, an empty array.
   */
  public static StackTraceElement[] getTestNGInfrastructure(
      StackTraceElement @Nullable [] stack, @Nullable ITestNGMethod method) {
    if (method == null || stack == null) {
      return new StackTraceElement[] {};
    }
    int slot = StackTraceTools.getTestRoot(stack, method);
    if (slot >= 0) {
      StackTraceElement[] r = new StackTraceElement[stack.length - slot];
      System.arraycopy(stack, slot, r, 0, r.length);
      return r;
    } else {
      return new StackTraceElement[0];
    }
  }
}
