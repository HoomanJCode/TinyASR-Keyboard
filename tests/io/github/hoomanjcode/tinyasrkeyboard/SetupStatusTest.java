package io.github.hoomanjcode.tinyasrkeyboard;

public final class SetupStatusTest {
    private static void check(boolean value) {
        if (!value) throw new AssertionError();
    }

    public static void main(String[] args) {
        for (int mask = 0; mask < 16; mask++) {
            SetupStatus status = new SetupStatus((mask & 1) != 0, (mask & 2) != 0,
                    (mask & 4) != 0, (mask & 8) != 0);
            check(status.completed == Integer.bitCount((mask & 1) == 0 ? mask & ~2 : mask));
            check(status.ready() == (mask == 15));
            check(!status.guidance().isEmpty());
        }
        check(!SetupStatus.offerBatterySettings(22, () -> { throw new AssertionError(); }));
        check(!SetupStatus.offerBatterySettings(23, () -> true));
        check(!SetupStatus.offerBatterySettings(34, () -> { throw new SecurityException(); }));
        boolean[] exempt = {false};
        for (boolean current : new boolean[]{false, true, false}) {
            exempt[0] = current;
            check(SetupStatus.offerBatterySettings(34, () -> exempt[0]) == !current);
        }
        System.out.println("Setup readiness, optional battery visibility and exemption changes passed");
    }
}
