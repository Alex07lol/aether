package dev.aether.fabric.net;

/** Regression self-tests for server endpoint parsing, SRV rules, virtual hosts, and diagnostics. */
public final class NetworkEndpointTest {

    public static void main(String[] args) {
        testExplicitAndDefaultPorts();
        testIpv6Parsing();
        testSrvEligibility();
        testVirtualHostNormalization();
        testConnectionIsolation();
        testSrvRecordParsing();
        testDiagnosticsDefaultOff();
        System.out.println("NetworkEndpointTest passed");
    }

    private static void testSrvRecordParsing() {
        ServerEndpoint.SrvRecord r = ServerEndpoint.parseSrvRecordData("0 5 25565 traffic.jartex.fun.");
        assertTrue(r != null, "valid SRV record should parse");
        assertEq(0, r.priority, "SRV priority");
        assertEq(5, r.weight, "SRV weight");
        assertEq(25565, r.port, "SRV port");
        assertEq("traffic.jartex.fun", r.target, "SRV target trailing dot stripped");

        assertTrue(ServerEndpoint.parseSrvRecordData("0 5 25565 .") == null, "root dot target rejected");
        assertTrue(ServerEndpoint.parseSrvRecordData("bad data") == null, "malformed SRV rejected");
    }

    private static void testExplicitAndDefaultPorts() {
        ServerEndpoint.Parsed def = ServerEndpoint.parse("mc.hypixel.net", 25565);
        assertEq("mc.hypixel.net", def.host, "default host");
        assertEq(25565, def.port, "default port");
        assertTrue(!def.explicitPort, "default port should not be marked explicit");

        ServerEndpoint.Parsed custom = ServerEndpoint.parse("play.example.com:25566", 25565);
        assertEq("play.example.com", custom.host, "custom host");
        assertEq(25566, custom.port, "custom port");
        assertTrue(custom.explicitPort, "custom port should be marked explicit");

        ServerEndpoint.Parsed argPort = ServerEndpoint.parse("play.example.com", 25577);
        assertEq("play.example.com", argPort.host, "arg host");
        assertEq(25577, argPort.port, "arg port");
        assertTrue(!argPort.explicitPort, "bare host keeps arg port");
    }

    private static void testIpv6Parsing() {
        ServerEndpoint.Parsed bracketed = ServerEndpoint.parse("[2001:db8::1]:25566", 25565);
        assertEq("2001:db8::1", bracketed.host, "bracketed IPv6 host");
        assertEq(25566, bracketed.port, "bracketed IPv6 port");
        assertTrue(bracketed.explicitPort, "bracketed IPv6 explicit port");

        ServerEndpoint.Parsed bare = ServerEndpoint.parse("2001:db8::1", 25565);
        assertEq("2001:db8::1", bare.host, "bare IPv6 host");
        assertEq(25565, bare.port, "bare IPv6 port");
    }

    private static void testSrvEligibility() {
        assertTrue(ServerEndpoint.shouldResolveSrv("mc.hypixel.net", 25565, false),
            "domain on 25565 without explicit port should resolve SRV");
        assertTrue(!ServerEndpoint.shouldResolveSrv("mc.hypixel.net", 25566, true),
            "explicit custom port must skip SRV");
        assertTrue(!ServerEndpoint.shouldResolveSrv("mc.hypixel.net", 25566, false),
            "non-25565 port must skip SRV");
        assertTrue(!ServerEndpoint.shouldResolveSrv("127.0.0.1", 25565, false),
            "IPv4 literal must skip SRV");
        assertTrue(!ServerEndpoint.shouldResolveSrv("2001:db8::1", 25565, false),
            "IPv6 literal must skip SRV");
        assertTrue(!ServerEndpoint.shouldResolveSrv("localhost", 25565, false),
            "localhost must skip SRV");
    }

    private static void testVirtualHostNormalization() {
        assertEq("play.hypixel.net",
            ServerEndpoint.virtualHost("play.hypixel.net:25565.", "1.2.3.4"),
            "strip default port and trailing dot");
        assertEq("mc.example.com",
            ServerEndpoint.virtualHost("mc.example.com:25566", "1.2.3.4"),
            "strip custom port for virtual host");
        assertEq("2001:db8::1",
            ServerEndpoint.virtualHost("[2001:db8::1]:25566", "2001:db8::1"),
            "preserve IPv6 virtual host");
        assertEq("1.2.3.4\0FML\0",
            ServerEndpoint.virtualHost("play.example.com", "1.2.3.4\0FML\0"),
            "do not rewrite endpoints containing null-byte markers");
    }

    private static void testConnectionIsolation() {
        ServerEndpoint.setPendingVirtualHost("first.example.com");
        assertEq("first.example.com", ServerEndpoint.consumePendingVirtualHost(), "consume pending host");
        assertEq(null, ServerEndpoint.consumePendingVirtualHost(), "pending host cleared after consume");

        Object conn = new Object();
        ServerEndpoint.attachVirtualHost(conn, "second.example.com");
        assertEq("second.example.com", ServerEndpoint.virtualHostFor(conn), "attached host");
        ServerEndpoint.clearConnection(conn);
        assertEq(null, ServerEndpoint.virtualHostFor(conn), "cleared host");
    }

    private static void testDiagnosticsDefaultOff() {
        assertTrue(!NetworkDiagnostics.isEnabled(), "network diagnostics must be disabled by default");
        NetworkDiagnostics.setEnabled(true);
        assertTrue(NetworkDiagnostics.isEnabled(), "network diagnostics can be enabled");
        NetworkDiagnostics.setEnabled(false);
    }

    private static void assertEq(Object expected, Object actual, String msg) {
        if (expected == null ? actual != null : !expected.equals(actual)) {
            throw new AssertionError(msg + ": expected <" + expected + "> but got <" + actual + ">");
        }
    }

    private static void assertTrue(boolean condition, String msg) {
        if (!condition) {
            throw new AssertionError(msg);
        }
    }
}
