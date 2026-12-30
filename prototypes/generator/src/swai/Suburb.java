package swai;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.SplittableRandom;
import static swai.World.SIZE;

/** Улицы, участки с выходом к тротуару, детские площадки и деревья. */
final class Suburb {
    private static final int END = SIZE - 1;

    // Локальные оси участка идут вдоль тротуара и в глубину двора.
    private record Lot(int x, int z, int dx, int dz) {
        int col(int along, int depth) { return x + dz * along + dx * depth; }
        int row(int along, int depth) { return z - dx * along + dz * depth; }

        void put(char[][] grid, int along, int depth, char tile) {
            grid[row(along, depth)][col(along, depth)] = tile;
        }

        boolean available(char[][] grid, int half, int length) {
            for (int j = 1; j <= length; j++) {
                for (int i = -half; i <= half; i++) {
                    int a = col(i, j), b = row(i, j);
                    if (a <= 0 || a >= END || b <= 0 || b >= END || grid[b][a] != 'g') return false;
                }
            }
            return true;
        }

        boolean build(char[][] grid, SplittableRandom random, boolean playground) {
            int half = random.nextInt(2, 5);
            int front = random.nextInt(3, 6);
            int back = front + random.nextInt(3, 8);
            if (!available(grid, half + 1, back + 1)) return false;
            for (int i = -half; i <= half; i++)
                for (int j = front; j <= back; j++)
                    put(grid, i, j, playground ? 's' : 'h');
            for (int j = 1; j < front; j++) put(grid, 0, j, '+');
            if (playground) put(grid, 1, back - 1, 'b');
            else put(grid, 0, front - 1, 'd');
            return true;
        }
    }

    static void build(char[][] grid, RegionGenerator.Edges e, SplittableRandom random, SplittableRandom detail) {
        for (int z = 1; z < END; z++) Arrays.fill(grid[z], 1, END, 'g');
        int x = random.nextInt(16, 32), z = random.nextInt(16, 32);
        // Смещённые перекрёстки или кольцо вокруг центрального квартала.
        int r = random.nextInt(3) == 0 ? 9 : 0;
        for (int width = 2; width >= 1; width--) {
            street(grid, true, e.north(), 0, z - r, width);
            street(grid, true, e.south(), z + r, END, width);
            street(grid, false, e.west(), 0, x - r, width);
            street(grid, false, e.east(), x + r, END, width);
            street(grid, false, z - r, Math.min(e.north(), x - r), Math.max(e.north(), x + r), width);
            street(grid, false, z + r, Math.min(e.south(), x - r), Math.max(e.south(), x + r), width);
            street(grid, true, x - r, Math.min(e.west(), z - r), Math.max(e.west(), z + r), width);
            street(grid, true, x + r, Math.min(e.east(), z - r), Math.max(e.east(), z + r), width);
        }

        var lots = new ArrayList<Lot>();
        for (int b = 1; b < END; b++) {
            for (int a = 1; a < END; a++) {
                if (grid[b][a] != '+') continue;
                if (grid[b - 1][a] == '=') lots.add(new Lot(a, b, 0, 1));
                if (grid[b + 1][a] == '=') lots.add(new Lot(a, b, 0, -1));
                if (grid[b][a - 1] == '=') lots.add(new Lot(a, b, 1, 0));
                if (grid[b][a + 1] == '=') lots.add(new Lot(a, b, -1, 0));
            }
        }
        int houses = 0;
        for (int i = lots.size() - 1; i >= 0; i--) {
            Collections.swap(lots, i, random.nextInt(i + 1));
            Lot lot = lots.get(i);
            boolean park = houses > 1 && random.nextInt(7) == 0;
            if (lot.build(grid, random, park) && !park) houses++;
        }
        for (int b = 2; b < END - 1; b++) {
            for (int a = 2; a < END - 1; a++) {
                if (grid[b][a] == 'g' && detail.nextInt(11) == 0 && roomForTree(grid, a, b)) {
                    grid[b][a] = 't';
                }
            }
        }
    }

    private static boolean roomForTree(char[][] grid, int x, int z) {
        for (int b = z - 1; b <= z + 1; b++)
            for (int a = x - 1; a <= x + 1; a++)
                if (!World.open(grid[b][a])) return false;
        return true;
    }

    private static void street(char[][] grid, boolean vertical, int axis, int from, int to, int width) {
        for (int i = Math.max(0, from - width); i <= Math.min(END, to + width); i++) {
            for (int j = axis - width; j <= axis + width; j++)
                grid[vertical ? i : j][vertical ? j : i] = width == 2 ? '+' : '=';
        }
    }
}
