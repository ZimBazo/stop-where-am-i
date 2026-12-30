package swai;

import static swai.Lobby.SIZE;

/** Участок офиса для генерации и переходов. Все координаты на границе класса — мировые. */
public final class OfficePlan {
    private final char[][] cells;
    private final int originX, originZ;
    private final int highX, highZ;
    private final boolean wide;
    private final VentPlan vent;

    /** План участка, в который попадает блок (x, z). На 0.1 воздуховода нет. */
    public static OfficePlan at(long seed, int x, int z, boolean withVent) {
        return new OfficePlan(seed, Math.floorDiv(x, SIZE), Math.floorDiv(z, SIZE), withVent);
    }

    private OfficePlan(long seed, int rx, int rz, boolean withVent) {
        originX = rx * SIZE;
        originZ = rz * SIZE;
        cells = Lobby.region(seed, rx, rz);
        long profile = Lobby.finish(seed, rx, rz);
        highX = originX + 16 + (int) (profile & 15);
        highZ = originZ + 16 + (int) ((profile >>> 4) & 15);
        wide = (profile & 256) != 0;
        if (withVent) {
            var local = VentPlan.choose(seed, rx, rz, cells);
            vent = new VentPlan(originX + local.x(), originZ + local.z(),
                    local.dx(), local.dz(), local.length());
        } else {
            vent = null;
        }
    }

    public char cell(int x, int z) {
        return cells[z - originZ][x - originX];
    }

    /** Высокая секция с двумя низкими перемычками. */
    public boolean raised(int x, int z) {
        int along = Math.abs(wide ? x - highX : z - highZ);
        int across = Math.abs(wide ? z - highZ : x - highX);
        return across <= 6 && along <= 14 && along != 7;
    }

    /** Решётка и ось хода в мире или null для участка без вентиляции. */
    public VentPlan vent() {
        return vent;
    }
}
