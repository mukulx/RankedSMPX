package dev.mukulx.rankedsmpx.utils;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

class UpdateCheckerTest {
  @Test
  void onlyAdvertisesNewerReleases() {
    assertFalse(UpdateChecker.isNewer("3.1.0", "3.0.1"));
    assertFalse(UpdateChecker.isNewer("3.1.0", "v3.1.0"));
    assertFalse(UpdateChecker.isNewer("3.1.0", "3.1.0-beta"));
    assertTrue(UpdateChecker.isNewer("3.1.0", "v3.10.0"));
    assertTrue(UpdateChecker.isNewer("3.1.0", "3.1.1"));
  }
}
