package dev.powerkeys.ants;

/** The wild ants. Each has its own model (see ants-art/wild_ants_model.py), drawn at {@code renderScale}. */
public enum AntKind {
    //      id             health speed  bite  width  height scale  model      hostile  egg colours
    TINY("tiny_ant", 4, 0.36, 1, 0.5F, 0.35F, 0.35F, "tiny", true, 0xC0461E, 0x281612),
    WORKER("worker_ant", 10, 0.30, 2, 0.7F, 0.5F, 0.55F, "worker", true, 0x24202A, 0x5A4632),
    RED("red_ant", 20, 0.30, 4, 0.9F, 0.65F, 0.7F, "medium", false, 0x962A1C, 0xA03C28),
    BROWN("brown_ant", 20, 0.30, 4, 0.9F, 0.65F, 0.7F, "medium", false, 0x5C3820, 0x784C2C),
    SOLDIER("soldier_ant", 30, 0.32, 6, 0.95F, 0.85F, 0.85F, "soldier", false, 0x621E14, 0x281210),
    QUEEN("queen_ant", 150, 0.15, 8, 1.6F, 1.4F, 1.3F, "queen", false, 0x401E12, 0xBE963C);

    public final String id, model;
    public final int health, bite, eggBase, eggSpots;
    public final double speed;
    public final float width, height, renderScale;
    public final boolean hostile;

    AntKind(String id, int health, double speed, int bite, float width, float height, float renderScale, String model, boolean hostile, int eggBase, int eggSpots) {
        this.id = id; this.health = health; this.speed = speed; this.bite = bite; this.width = width; this.height = height;
        this.renderScale = renderScale; this.model = model; this.hostile = hostile; this.eggBase = eggBase; this.eggSpots = eggSpots;
    }
}
