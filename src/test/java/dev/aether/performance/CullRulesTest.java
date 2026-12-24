package dev.aether.performance;

import dev.aether.TestSupport;

/**
 * Guards the culling rule the entity render hook applies: the distance boundary, the switch that
 * makes the occlusion probe optional, and the bound that keeps the probe affordable.
 */
public final class CullRulesTest {

    public static void main(String[] args) {
        TestSupport.assertTrue(!CullRules.beyond(64.0D, 10.0D, 0.0D, 0.0D), "inside the distance");
        TestSupport.assertTrue(!CullRules.beyond(64.0D, 64.0D, 0.0D, 0.0D),
            "an entity exactly at the cull distance is kept");
        TestSupport.assertTrue(CullRules.beyond(64.0D, 64.5D, 0.0D, 0.0D),
            "one just past it is not");
        TestSupport.assertTrue(!CullRules.beyond(0.0D, 5000.0D, 0.0D, 0.0D),
            "a zero distance disables the distance rule instead of culling everything");
        TestSupport.assertTrue(CullRules.beyond(10.0D, 6.0D, 6.0D, 6.0D),
            "the test is a sphere, not one axis");

        TestSupport.assertTrue(CullRules.cull(64.0D, 100.0D, 0.0D, 0.0D, false, false),
            "distance alone culls even with the probe off");
        TestSupport.assertTrue(!CullRules.cull(64.0D, 10.0D, 0.0D, 0.0D, true, false),
            "in range and visible is drawn");
        TestSupport.assertTrue(CullRules.cull(64.0D, 10.0D, 0.0D, 0.0D, true, true),
            "hidden is culled when the switch is on");
        TestSupport.assertTrue(!CullRules.cull(64.0D, 10.0D, 0.0D, 0.0D, false, true),
            "and kept when the switch is off");

        TestSupport.assertTrue(Math.abs(CullRules.probeDistance(128.0D) - CullRules.PROBE_LIMIT) < 1e-9D,
            "the probe stops at its own limit, however large the cull distance is");
        TestSupport.assertTrue(Math.abs(CullRules.probeDistance(16.0D) - 16.0D) < 1e-9D,
            "and is never longer than the cull distance");
        TestSupport.assertTrue(CullRules.probeDistance(0.0D) == 0.0D, "a disabled rule probes nothing");
        TestSupport.assertTrue(CullRules.withinProbe(128.0D, 40.0D, 0.0D, 0.0D),
            "a nearby entity is probed");
        TestSupport.assertTrue(!CullRules.withinProbe(128.0D, 60.0D, 0.0D, 0.0D),
            "an entity beyond the probe limit is not");
        TestSupport.assertTrue(!CullRules.withinProbe(0.0D, 1.0D, 0.0D, 0.0D),
            "and with the rule off nothing is probed");

        System.out.println("CullRulesTest passed");
    }
}
