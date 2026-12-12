package com.example.zombieai.ai;

/**
 * From which side a hit came, relative to the way the zombie faces (its body orientation and the real flight / attack
 * direction of the hit; never the attacker's screen or camera). When the side is not clear the answer is DEFAULT: the
 * ordinary headshot reaction.
 */
public enum HitDirection {
    DEFAULT, FROM_RIGHT, FROM_LEFT, FROM_BEHIND;

    /** Needed: how reliable the direction is, and how clearly one axis wins (hits from the diagonals stay DEFAULT). */
    private static final double MIN_CONFIDENCE = 0.45, MIN_MARGIN = 0.2;

    public static HitDirection of(HitReaction.Hit hit) {
        if (hit == null || !(hit.conf() >= MIN_CONFIDENCE)) return DEFAULT;
        double f = hit.dF(), r = hit.dR();   // f < 0: travels toward the back (shot from the front); r > 0: travels toward its right
        double m = Math.sqrt(f * f + r * r);
        if (!(m > 1.0E-6)) return DEFAULT;
        f /= m;
        r /= m;
        if (Math.abs(Math.abs(f) - Math.abs(r)) < MIN_MARGIN) return DEFAULT;
        if (Math.abs(f) > Math.abs(r)) return f > 0.0 ? FROM_BEHIND : DEFAULT;   // from the front = the existing reaction
        return r > 0.0 ? FROM_LEFT : FROM_RIGHT;                                // travelling toward its right = shot from its left
    }

    /** The headshot fall that goes with it. */
    public int fallVariant() {
        switch (this) {
            case FROM_RIGHT: return RiseMath.SIDE_FALL_RIGHT;
            case FROM_LEFT: return RiseMath.SIDE_FALL_LEFT;
            case FROM_BEHIND: return RiseMath.SIDE_FALL_BACK;
            default: return RiseMath.HEADSHOT_FALL;
        }
    }
}
