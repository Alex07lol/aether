package dev.aether.fabric.graphics;

public final class VulkanControlsTest {
    private static String current = "Original";
    public static String current() { return current; }
    public static String select(String name) {
        if ("broken".equals(name)) return "unavailable";
        current = name;
        return null;
    }
    public static String lastError() { return null; }

    public static void main(String[] args) throws Exception {
        String key = "luka.renderScale", flag = "luka.renderScaleNative";
        String old = System.getProperty(key), supported = System.getProperty(flag);
        try {
            System.setProperty(key,"85,nearest");
            System.clearProperty(flag);
            VulkanControls.scale(70);
            if (!"85,nearest".equals(System.getProperty(key))) throw new AssertionError("absent renderer");
            System.setProperty(flag,"true");
            VulkanControls.scale(90);
            if (!"85,nearest".equals(System.getProperty(key))) throw new AssertionError("user ceiling");
            VulkanControls.scale(70);
            if (!"70,nearest".equals(System.getProperty(key))) throw new AssertionError("scale");
            VulkanControls.scale(100);
            if (!"85,nearest".equals(System.getProperty(key))) throw new AssertionError("restore");
            VulkanControls.resolve(VulkanControlsTest.class);
            VulkanControls.apply("test");
            if (!"test".equals(current) || VulkanControls.apply("broken")==null) throw new AssertionError("pack");
            VulkanControls.apply(null);
            if (!"Original".equals(current)) throw new AssertionError("pack restore");
            VulkanControls.apply("test");
            current = "changed manually";
            VulkanControls.apply(null);
            if (!"changed manually".equals(current)) throw new AssertionError("manual choice");
        } finally {
            if (old == null) System.clearProperty(key); else System.setProperty(key, old);
            if (supported == null) System.clearProperty(flag); else System.setProperty(flag,supported);
        }
    }
}
