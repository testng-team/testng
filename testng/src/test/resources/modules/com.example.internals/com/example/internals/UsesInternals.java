package com.example.internals;

import org.testng.internal.invokers.IInvoker;
import org.testng.xml.internal.Parser;

/** Does not compile: the module org.testng exports neither package to this one. */
public class UsesInternals {
  IInvoker invoker;
  Parser parser;
}
