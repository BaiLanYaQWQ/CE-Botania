package net.bailanya.cebotania.bauble;

enum TravelSash {
    SOJOURNER(.035, .2, 2),
    GLOBETROTTER(.085, .3, 4),
    PLANESTRIDER(0, .2, 2);

    final double speed;
    final double jump;
    final int fallBuffer;

    TravelSash(double speed, double jump, int fallBuffer) {
        this.speed = speed;
        this.jump = jump;
        this.fallBuffer = fallBuffer;
    }

    static TravelSash fromId(String id) {
        return switch (id) {
            case BaubleEquipment.TRAVEL_BELT -> SOJOURNER;
            case BaubleEquipment.GLOBETROTTER_BELT -> GLOBETROTTER;
            case BaubleEquipment.PLANESTRIDER_BELT -> PLANESTRIDER;
            case null, default -> null;
        };
    }
}
