package com.example.zombieai.ai;

/** Shared by server and client: which get-up it is, how long it takes, and how far the zombie really crawls. */
public final class RiseMath {
    private RiseMath() {}

    public static final int NORMAL = 0, STOMACH = 1, BROKEN_BACK = 2, BROKEN_STOMACH = 3, HEADSHOT_FALL = 4,
            SIDE_FALL_RIGHT = 5, SIDE_FALL_LEFT = 6, SIDE_FALL_BACK = 7,
            PROC_BACK = 8, PROC_FRONT = 9,
            PROC_BROKEN = 10;   // broken legs, also worked out for each zombie: it rolls onto its stomach if needed and drags itself up on its arms   // worked out for each zombie (ProcPose); their length comes with the packet   // headshot falls by direction: shot from the right / left / behind
    private static final int[] TOTAL = {148, 190, 200, 230, 136, 136, 136, 136, 220, 220, 240};

    public static int total(int v) { return TOTAL[Math.max(0, Math.min(10, v))]; }

    /** Broken legs: the animation ends in a crawl and the zombie is held until the crawl takes over. */
    public static boolean broken(int v) { return v == BROKEN_BACK || v == BROKEN_STOMACH || v == PROC_BROKEN; }

    /** The headshot falls (they play where the zombie stands, no crawling forward). */
    public static boolean isFall(int v) { return v >= HEADSHOT_FALL && v <= SIDE_FALL_BACK; }

    public static boolean isProcedural(int v) { return v >= PROC_BACK; }

    public static float sm(float u) { u = Math.max(0.0F, Math.min(1.0F, u)); return u * u * (3.0F - 2.0F * u); }

    /** Blocks the zombie has moved forward by tick t of the animation (only the crawling get-ups move). */
    public static float dist(int v, float t) {
        return v == BROKEN_STOMACH ? 0.9F * sm((t - 165.0F) / 62.0F) : 0.0F;
    }

    public static int variant(boolean broken, boolean faceDown) {
        return broken ? (faceDown ? BROKEN_STOMACH : BROKEN_BACK) : (faceDown ? STOMACH : NORMAL);
    }
}
