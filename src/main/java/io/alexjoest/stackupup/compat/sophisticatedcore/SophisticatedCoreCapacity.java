package io.alexjoest.stackupup.compat.sophisticatedcore;

public final class SophisticatedCoreCapacity {
    private static final int NORMAL_STACK_LIMIT = 64;

    private SophisticatedCoreCapacity() {
    }

    public static int resolveBaseStackLimit(
        int original,
        int itemLimit,
        int nativeSlotLimit,
        int nativeStackMultiplier,
        int compatibilityLimit,
        boolean canStackBeyondNormal
    ) {
        if (!canStackBeyondNormal
            || itemLimit <= NORMAL_STACK_LIMIT
            || nativeSlotLimit < NORMAL_STACK_LIMIT
            || nativeStackMultiplier <= 0
            || compatibilityLimit <= NORMAL_STACK_LIMIT) {
            return original;
        }

        long expandedSlotLimit = scaleNativeLimit(nativeSlotLimit, compatibilityLimit);
        long itemStackLimit = (long) itemLimit * nativeStackMultiplier;
        return (int) Math.max(original, Math.min(expandedSlotLimit, itemStackLimit));
    }

    public static int resolveSlotLimit(int original, int nativeSlotLimit, int compatibilityLimit) {
        if (nativeSlotLimit < NORMAL_STACK_LIMIT || compatibilityLimit <= NORMAL_STACK_LIMIT) {
            return original;
        }

        return (int) Math.max(original, scaleNativeLimit(nativeSlotLimit, compatibilityLimit));
    }

    public static int resolveCloneStackLimit(boolean coreInventory, int original, int coreStackLimit) {
        return coreInventory ? coreStackLimit : original;
    }

    private static long scaleNativeLimit(int nativeSlotLimit, int compatibilityLimit) {
        long scaledLimit = (long) nativeSlotLimit * compatibilityLimit / NORMAL_STACK_LIMIT;
        return Math.max(1L, Math.min(Integer.MAX_VALUE, scaledLimit));
    }
}
