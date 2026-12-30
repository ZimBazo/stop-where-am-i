package swai;

import java.util.Arrays;
import java.util.SplittableRandom;

/** Каждый участок строится по сиду и координатам, без загрузки соседей. */
record RegionGenerator(long salt, int margin, Gaps gaps, Layout layout) {
    static final int SIZE = 48;
    private static final long LAYOUT = 0x5cac57dcce0df324L;
    private static final long DETAIL = 0xb906d22819161f6dL;
    private static final long EAST = 0xd158fb35e7c93a2dL;
    private static final long SOUTH = 0x779c47aab7038110L;

    record Edges(int north, int east, int south, int west) {}

    @FunctionalInterface
    interface Layout {
        void build(char[][] cells, Edges edges, SplittableRandom rooms, SplittableRandom detail);
    }

    // Перемешивание SplitMix64. Полные 32 бита каждой координаты входят в ключ.
    static long mix(long x) {
        x = (x ^ (x >>> 30)) * 0xbf58476d1ce4e5b9L;
        x = (x ^ (x >>> 27)) * 0x94d049bb133111ebL;
        return x ^ (x >>> 31);
    }

    private long key(long seed, int x, int z, long channel) {
        long position = ((long) x << 32) | Integer.toUnsignedLong(z);
        return mix(mix(position) ^ seed ^ channel ^ salt);
    }

    private int crossing(long edgeKey) {
        return margin + Math.floorMod(edgeKey, SIZE - 2 * margin);
    }

    char[][] region(long seed, int x, int z) {
        // Вертикальная граница принадлежит западному соседу, горизонтальная — северному.
        long north = key(seed, x, z - 1, SOUTH);
        long east = key(seed, x, z, EAST);
        long south = key(seed, x, z, SOUTH);
        long west = key(seed, x - 1, z, EAST);
        Edges edges = new Edges(crossing(north), crossing(east), crossing(south), crossing(west));
        char[][] cells = new char[SIZE][SIZE];
        for (char[] row : cells) Arrays.fill(row, '#');
        layout.build(cells, edges, new SplittableRandom(key(seed, x, z, LAYOUT)),
                new SplittableRandom(key(seed, x, z, DETAIL)));
        gaps.open(cells, north, false, 0);
        gaps.open(cells, south, false, SIZE - 1);
        gaps.open(cells, west, true, 0);
        gaps.open(cells, east, true, SIZE - 1);
        return cells;
    }

    /** Боковые проёмы между основными проходами. Оба предела каждого диапазона включены. */
    record Gaps(char tile, int minWidth, int maxWidth, int minSpacing, int maxSpacing) {
        private void open(char[][] cells, long edgeKey, boolean vertical, int border) {
            var random = new SplittableRandom(mix(edgeKey));
            int i = random.nextInt(1, 9);
            while (i < SIZE - 2) {
                int end = Math.min(SIZE - 1, i + random.nextInt(minWidth, maxWidth + 1));
                for (; i < end; i++) {
                    int x = vertical ? border : i;
                    int z = vertical ? i : border;
                    if (cells[z][x] == '#') cells[z][x] = tile;
                }
                i += random.nextInt(minSpacing, maxSpacing + 1);
            }
        }
    }
}
