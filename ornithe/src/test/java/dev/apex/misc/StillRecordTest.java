package dev.apex.misc;

import static org.junit.jupiter.api.Assertions.assertFalse;

import net.jqwik.api.Example;

/**
 * FIX P1.24: a player record without a pose (a still picture of the capture frame) is never
 * replayed; vanilla draws it. See StillRecordOracleTest in the oracle set for why.
 */
class StillRecordTest {
    @Example
    void aStillRecordIsNotExact() {
        assertFalse(Tableau.stillRecordExact());
    }
}
