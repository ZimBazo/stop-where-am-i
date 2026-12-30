package swai;

import java.util.Arrays;
import java.util.HashSet;
import static swai.Lobby.SIZE;

/** Отдельная проверка настоящего лаза, независимого от целей в окне Survey. */
final class VentChecks {
    static void sweep(int count) {
        var reference = verify(1847, 0, 0);
        if (!reference.equals(new VentPlan(26, 40, 0, -1, 7))) {
            throw new AssertionError("Изменился лаз сида 1847: " + reference);
        }
        char[][] cells = Lobby.region(1847, 0, 0);
        for (int z = 24; z <= reference.z(); z++) {
            if (!World.open(cells[z][26])) throw new AssertionError("Перекрыт прямой путь к лазу сида 1847");
        }
        for (long seed : new long[]{Long.MIN_VALUE, Long.MAX_VALUE, -1}) verify(seed, -12, 7);
        var points = new HashSet<Integer>();
        for (int i = 0; i < count; i++) {
            var plan = verify(i, 0, 0);
            points.add(plan.z() * SIZE + plan.x());
            verify(i, i % 7 - 3, i % 11 - 5);
        }
        if (count >= 100 && points.size() < 10) throw new AssertionError("Лазы почти не меняют положение");
        System.err.printf("Лазы · %d сидов · %d разных позиций на центральном участке%n", count, points.size());
    }

    private static VentPlan verify(long seed, int rx, int rz) {
        char[][] cells = Lobby.region(seed, rx, rz);
        var plan = VentPlan.choose(seed, rx, rz, cells);
        String context = "сид " + seed + ", участок (" + rx + ", " + rz + "), " + plan;
        verifyOffice(seed, rx, rz, cells, plan, context);
        char[][] copy = Lobby.region(seed, rx, rz);
        if (!Arrays.deepEquals(cells, copy) || !plan.equals(VentPlan.choose(seed, rx, rz, copy))) {
            throw new AssertionError("Изменился план или выбор лаза, " + context);
        }
        if (Math.abs(plan.dx()) + Math.abs(plan.dz()) != 1 || plan.length() < 7 || plan.length() > 14) {
            throw new AssertionError("Неверная ось канала, " + context);
        }
        for (int step = 0; step <= plan.length(); step++) {
            int x = plan.x() + step * plan.dx(), z = plan.z() + step * plan.dz();
            if (x < 1 || x >= SIZE - 1 || z < 1 || z >= SIZE - 1) {
                throw new AssertionError("Стены канала выходят за границу, " + context);
            }
        }
        int x = plan.x(), z = plan.z(), approaches = 0;
        for (int offset : new int[]{-1, 1}) {
            if (World.open(cells[z][x + offset])) approaches++;
            if (World.open(cells[z + offset][x])) approaches++;
        }
        if (approaches < 3 || !World.open(cells[z][x])) throw new AssertionError("Нет подходов, " + context);
        // Даже если считать открытый люк препятствием, игрок должен обойти его с любой стороны.
        cells[z][x] = '#';
        try {
            new Survey(cells, false);
        } catch (IllegalStateException error) {
            throw new AssertionError("Люк перекрыл проход, " + context, error);
        }
        System.out.printf("лаз %d %d %d %s%n", seed, rx, rz, plan);
        return plan;
    }

    // Сверяем мировые координаты с локальным расчётом альфы 2, включая участки левее нуля.
    private static void verifyOffice(long seed, int rx, int rz, char[][] cells, VentPlan local, String context) {
        int left = rx * SIZE, top = rz * SIZE;
        var expected = new VentPlan(left + local.x(), top + local.z(), local.dx(), local.dz(), local.length());
        var office = OfficePlan.at(seed, left, top, true);
        var red = OfficePlan.at(seed, left + SIZE - 1, top + SIZE - 1, false);
        int endX = expected.x() + expected.dx() * expected.length();
        int endZ = expected.z() + expected.dz() * expected.length();
        if (!expected.equals(office.vent()) || red.vent() != null
                || !expected.equals(OfficePlan.at(seed, expected.x(), expected.z(), true).vent())
                || !expected.equals(OfficePlan.at(seed, endX, endZ, true).vent())) {
            throw new AssertionError("Лаз при генерации, спуске и выходе не совпал, " + context);
        }
        long profile = Lobby.finish(seed, rx, rz);
        boolean wide = (profile & 256) != 0;
        for (int z = 0; z < SIZE; z++) {
            for (int x = 0; x < SIZE; x++) {
                int dx = Math.abs(x - 16 - (int) (profile & 15));
                int dz = Math.abs(z - 16 - (int) ((profile >>> 4) & 15));
                int along = wide ? dx : dz, across = wide ? dz : dx;
                boolean high = along <= 14 && along != 7 && across <= 6;
                int bx = left + x, bz = top + z;
                if (office.cell(bx, bz) != cells[z][x] || red.cell(bx, bz) != cells[z][x]
                        || office.raised(bx, bz) != high || red.raised(bx, bz) != high) {
                    throw new AssertionError("Изменился столбец (" + bx + ", " + bz + "), " + context);
                }
            }
        }
    }
}
