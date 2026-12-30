package swai;

import static swai.Lobby.SIZE;

/** Решётка и ось подземного хода. choose даёт локальные координаты, OfficePlan — мировые. */
public record VentPlan(int x, int z, int dx, int dz, int length) {
    private static final int[] DX = {1, 0, -1, 0};
    private static final int[] DZ = {0, 1, 0, -1};
    private static final int MIN_STEPS = 7;
    private static final int MAX_STEPS = 16;

    public static VentPlan choose(long seed, int regionX, int regionZ, char[][] cells) {
        long key = Lobby.finish(seed ^ 0x74eaab36963bd041L, regionX, regionZ);
        int entry = entrance(cells);
        int hatch = findHatch(cells, entry, key);
        int x = hatch % SIZE, z = hatch / SIZE;
        int length = 7 + (int) (key & 7);
        int direction = (int) (key >>> 3 & 3);
        // Для обоих торцов и боковых стен оставляем хотя бы по одному блоку.
        if (!inside(x + DX[direction] * length, z + DZ[direction] * length)) {
            direction = (direction + 2) % 4;
        }
        return new VentPlan(x, z, DX[direction], DZ[direction], length);
    }

    // При равной удалённости повторяем порядок поиска Minecraft: X растёт, +Z раньше −Z.
    private static int entrance(char[][] cells) {
        int center = SIZE / 2;
        for (int distance = 0; distance < SIZE; distance++) {
            for (int dx = -distance; dx <= distance; dx++) {
                int x = center + dx;
                int dz = distance - Math.abs(dx);
                if (clear(cells, x, center + dz)) return (center + dz) * SIZE + x;
                if (dz != 0 && clear(cells, x, center - dz)) return (center - dz) * SIZE + x;
            }
        }
        throw new IllegalStateException("На участке нет свободного места для входа");
    }

    private static boolean clear(char[][] cells, int x, int z) {
        return inside(x, z) && open(cells, x, z) && open(cells, x - 1, z) && open(cells, x + 1, z)
                && open(cells, x, z - 1) && open(cells, x, z + 1);
    }

    private static int findHatch(char[][] cells, int entry, long key) {
        short[] queue = new short[SIZE * SIZE];
        boolean[] seen = new boolean[SIZE * SIZE];
        queue[0] = (short) entry;
        seen[entry] = true;
        int head = 0, tail = 1, best = -1;
        long bestScore = -1;
        for (int steps = 0; head < tail; steps++) {
            int end = tail;
            while (head < end) {
                int id = queue[head++];
                int x = id % SIZE, z = id / SIZE;
                if (steps >= MIN_STEPS && inside(x, z) && bypass(cells, x, z)) {
                    // Прямой маршрут предпочтительнее, среди равноценных выбираем по сиду.
                    boolean straight = Math.abs(x - entry % SIZE) == steps || Math.abs(z - entry / SIZE) == steps;
                    long score = RegionGenerator.mix(key ^ id) >>> 2;
                    if (straight) score |= 1L << 62;
                    if (score > bestScore) {
                        best = id;
                        bestScore = score;
                    }
                }
                for (int i = 0; i < 4; i++) {
                    int a = x + DX[i], b = z + DZ[i], next = b * SIZE + a;
                    if (a < 0 || b < 0 || a >= SIZE || b >= SIZE || seen[next] || !open(cells, a, b)) continue;
                    queue[tail++] = (short) next;
                    seen[next] = true;
                }
            }
            if (steps >= MAX_STEPS && best >= 0) return best;
        }
        throw new IllegalStateException("Нет места для лаза с обходом");
    }

    // Каждая свободная диагональ связывает два соседних подхода в обход решётки.
    private static boolean bypass(char[][] cells, int x, int z) {
        int approaches = 0, links = 0;
        for (int i = 0; i < 4; i++) {
            int j = (i + 1) % 4;
            if (!open(cells, x + DX[i], z + DZ[i])) continue;
            approaches++;
            if (open(cells, x + DX[j], z + DZ[j])
                    && open(cells, x + DX[i] + DX[j], z + DZ[i] + DZ[j])) links++;
        }
        return approaches >= 3 && links >= approaches - 1;
    }

    private static boolean inside(int x, int z) {
        return x > 0 && z > 0 && x < SIZE - 1 && z < SIZE - 1;
    }

    private static boolean open(char[][] cells, int x, int z) {
        return cells[z][x] != '#' && cells[z][x] != 'p';
    }
}
