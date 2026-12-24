package dev.aether.fabric.net;

import dev.aether.fabric.ui.TooltipScrollState;
import java.util.Map;

/** Unit tests for ServerModulePolicy and TooltipScrollState. */
public final class ServerModulePolicyTest {

    public static void main(String[] args) {
        testPolicyApplyAndRestore();
        testTooltipScrollClamping();
        System.out.println("ServerModulePolicyTest passed");
    }

    private static void testPolicyApplyAndRestore() {
        final boolean[] disabledCalled = {false};
        ServerModulePolicy.applyRestriction("freelook", "Disabled on server", true, new Runnable() {
            @Override
            public void run() {
                disabledCalled[0] = true;
            }
        });
        assertTrue(disabledCalled[0], "restriction should invoke disable callback when enabled");
        assertTrue(ServerModulePolicy.isRestricted("freelook"), "module should be marked restricted");
        assertEq("Disabled on server", ServerModulePolicy.reason("freelook"), "reason preserved");

        Map<String, Boolean> restore = ServerModulePolicy.clearAll();
        assertTrue(Boolean.TRUE.equals(restore.get("freelook")), "original enabled preference preserved");
        assertTrue(!ServerModulePolicy.isRestricted("freelook"), "restriction cleared on disconnect");
    }

    private static void testTooltipScrollClamping() {
        TooltipScrollState.reset();
        TooltipScrollState.onDraw(40, 200);
        assertTrue(TooltipScrollState.isActive(), "tooltip should be active after draw");
        TooltipScrollState.onWheel(-120, 200);
        assertTrue(TooltipScrollState.scrollY() > 0, "scrolling down increases offset on tall tooltip");
        TooltipScrollState.onWheel(120, 200);
        assertEq(0, TooltipScrollState.scrollY(), "scrolling up returns to 0");
        TooltipScrollState.reset();
    }

    private static void assertEq(Object expected, Object actual, String msg) {
        if (expected == null ? actual != null : !expected.equals(actual)) {
            throw new AssertionError(msg + ": expected <" + expected + "> got <" + actual + ">");
        }
    }

    private static void assertTrue(boolean cond, String msg) {
        if (!cond) throw new AssertionError(msg);
    }
}
