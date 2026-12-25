package com.example.consumer;

import org.testng.annotations.Test;

public class GroupsTest extends ConsumerTest {

  @Test(groups = "slow")
  public void slow() {}
}
