package dev.powerkeys;

/** Validated, deliberately small subset of summon customization accepted from clients. */
public record CompanionPreset(String name, String entity, String passenger, double health, double speed, double jump) {
    public static final double STANDARD_HEALTH = 40;
    public static final double STANDARD_SPEED = 0.25;
    public static final double STANDARD_JUMP = 0.7;

    public boolean paired() { return !passenger.isBlank(); }
    public double effectiveHealth() { return paired() ? STANDARD_HEALTH : health; }
    public double effectiveSpeed() { return paired() ? STANDARD_SPEED : speed; }
    public double effectiveJump() { return paired() ? STANDARD_JUMP : jump; }

    public static CompanionPreset parse(String json) {
        try {
            CompanionPreset p = new com.google.gson.Gson().fromJson(json, CompanionPreset.class);
            if (p == null || p.name == null || p.entity == null || p.passenger == null
                    || p.name.length() > 32 || p.entity.length() > 128 || p.passenger.length() > 128
                    || !Double.isFinite(p.health) || p.health < 1 || p.health > 1024
                    || !Double.isFinite(p.speed) || p.speed < 0.01 || p.speed > 2
                    || !Double.isFinite(p.jump) || p.jump < 0 || p.jump > 2) return null;
            return p;
        } catch (RuntimeException e) { return null; }
    }
}
