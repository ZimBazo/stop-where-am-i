package swai;

import java.util.Arrays;
import java.util.SplittableRandom;

/** Участок зависит только от мира и координат. Соседние участки ему не нужны. */
record World(long seed, boolean summer) {
    static final int SIZE = 48;
    static final String BLOCKED = "#pthb";
    private static final long LAYOUT = 0x5cac57dcce0df324L;
    private static final long DETAIL = 0xb906d22819161f6dL;
    private static final long EAST = 0xd158fb35e7c93a2dL;
    private static final long SOUTH = 0x779c47aab7038110L;

    record Edges(int north, int east, int south, int west) {}

    // Перемешивание SplitMix64. Полные 32 бита каждой координаты входят в ключ.
    static long mix(long x) {
        x = (x ^ (x >>> 30)) * 0xbf58476d1ce4e5b9L;
        x = (x ^ (x >>> 27)) * 0x94d049bb133111ebL;
        return x ^ (x >>> 31);
    }

    private long key(int x, int z, long channel) {
        long position = ((long) x << 32) | Integer.toUnsignedLong(z);
        return mix(mix(position) ^ seed ^ channel ^ (summer ? 0x68cc58f4082b9143L : 0L));
    }

    private int crossing(int x, int z, long axis) {
        int margin = summer ? 13 : 5;
        return margin + Math.floorMod(key(x, z, axis), SIZE - 2 * margin);
    }

    char[][] region(int x, int z) {
        // Вертикальная граница принадлежит западному соседу, горизонтальная — северному.
        Edges edges = new Edges(crossing(x, z - 1, SOUTH), crossing(x, z, EAST),
                crossing(x, z, SOUTH), crossing(x - 1, z, EAST));
        var layout = new SplittableRandom(key(x, z, LAYOUT));
        var detail = new SplittableRandom(key(x, z, DETAIL));
        char[][] cells = new char[SIZE][SIZE];
        for (char[] row : cells) Arrays.fill(row, '#');
        if (summer) Suburb.build(cells, edges, layout, detail);
        else Lobby.build(cells, edges, layout, detail);
        // Помимо основного проёма возможны боковые проходы или общие газоны.
        gaps(cells, key(x, z - 1, SOUTH), false, 0);
        gaps(cells, key(x, z, SOUTH), false, SIZE - 1);
        gaps(cells, key(x - 1, z, EAST), true, 0);
        gaps(cells, key(x, z, EAST), true, SIZE - 1);
        return cells;
    }

    private void gaps(char[][] cells, long edgeKey, boolean vertical, int border) {
        var random = new SplittableRandom(mix(edgeKey));
        int i = random.nextInt(1, 9);
        while (i < SIZE - 2) {
            int end = Math.min(SIZE - 1, i + (summer ? random.nextInt(8, 25) : random.nextInt(2, 9)));
            for (; i < end; i++) {
                int x = vertical ? border : i;
                int z = vertical ? i : border;
                if (cells[z][x] == '#') cells[z][x] = summer ? 'g' : '.';
            }
            i += summer ? random.nextInt(3, 8) : random.nextInt(5, 14);
        }
    }

    char[][] window(int x, int z, int radius) {
        if (radius < 0 || radius > 2) throw new IllegalArgumentException("Радиус от 0 до 2");
        int count = 2 * radius + 1;
        char[][] result = new char[count * SIZE][count * SIZE];
        for (int dz = 0; dz < count; dz++) {
            for (int dx = 0; dx < count; dx++) {
                char[][] part = region(x + dx - radius, z + dz - radius);
                for (int i = 0; i < SIZE; i++) {
                    System.arraycopy(part[i], 0, result[dz * SIZE + i], dx * SIZE, SIZE);
                }
            }
        }
        return result;
    }

    static boolean open(char tile) {
        return BLOCKED.indexOf(tile) < 0;
    }
}
