package swai;

import java.util.Arrays;
import java.util.SplittableRandom;

/** Перегородки между комнатами и длинные проходы уровня 0. */
public final class Lobby {
    public static final int SIZE = RegionGenerator.SIZE;
    private static final RegionGenerator GENERATOR = new RegionGenerator(
            0L, 5, new RegionGenerator.Gaps('.', 2, 8, 5, 13), Lobby::build);
    private static final int END = SIZE - 1;
    private final char[][] cells;
    private final SplittableRandom random;

    private Lobby(char[][] cells, SplittableRandom random) {
        this.cells = cells;
        this.random = random;
    }

    /** Возвращает новый план [локальный Z][локальный X]. Координаты x и z заданы в участках. */
    public static char[][] region(long seed, int x, int z) {
        return GENERATOR.region(seed, x, z);
    }

    /** Отделка столбца по мировым координатам блоков. Не меняет планировку участка. */
    public static long finish(long seed, int x, int z) {
        long position = ((long) x << 32) | Integer.toUnsignedLong(z);
        return RegionGenerator.mix(RegionGenerator.mix(position) ^ seed ^ 0x8b9c12de51cdf49bL);
    }

    private static void build(char[][] cells, RegionGenerator.Edges edge,
                              SplittableRandom random, SplittableRandom detail) {
        for (int z = 1; z < END; z++) Arrays.fill(cells[z], 1, END, '.');
        var lobby = new Lobby(cells, random);
        boolean vertical = random.nextBoolean();
        int lane = random.nextInt(10, END - 13);
        int width = random.nextInt(2, 5);
        // Два крыла разделяет свободный коридор по всей длине участка.
        if (vertical) {
            lobby.divide(1, 1, lane, END);
            lobby.divide(lane + width + 2, 1, END, END);
        } else {
            lobby.divide(1, 1, END, lane);
            lobby.divide(1, lane + width + 2, END, END);
        }
        lobby.partition(vertical, lane, 1, END);
        lobby.partition(vertical, lane + width + 1, 1, END);
        for (int i = -1; i <= 1; i++) {
            lobby.door(true, 0, edge.west() + i);
            lobby.door(true, END, edge.east() + i);
            lobby.door(false, 0, edge.north() + i);
            lobby.door(false, END, edge.south() + i);
        }
        for (int z = 2; z < END - 1; z++) {
            for (int x = 2; x < END - 1; x++) {
                int axis = vertical ? x : z;
                if ((axis <= lane || axis > lane + width) && detail.nextInt(36) == 0
                        && clear(cells, x, z)) cells[z][x] = 'p';
            }
        }
        // Пятна и свет не влияют на проходимость.
        for (int i = 0; i < 10; i++) {
            int x = detail.nextInt(2, END - 4), z = detail.nextInt(2, END - 4);
            for (int j = 0; j < 8; j++) {
                int a = x + detail.nextInt(4), b = z + detail.nextInt(3);
                if (cells[b][a] == '.') cells[b][a] = 'w';
            }
        }
        for (int z = 3; z < END; z += 5) {
            for (int x = 3; x < END; x += 6) {
                if (cells[z][x] == '.' && detail.nextInt(5) != 0) cells[z][x] = 'l';
            }
        }
    }

    private static boolean clear(char[][] cells, int x, int z) {
        for (int b = z - 1; b <= z + 1; b++)
            for (int a = x - 1; a <= x + 1; a++)
                if (cells[b][a] != '.') return false;
        return true;
    }

    // Полуоткрытые прямоугольники. Сначала делим обе половины, затем связываем их.
    private void divide(int x, int z, int right, int bottom) {
        int w = right - x, h = bottom - z;
        if (Math.max(w, h) < 10 || (Math.max(w, h) < 18 && random.nextInt(4) == 0)) return;
        boolean vertical = w > h || (w == h && random.nextBoolean());
        if (vertical) {
            int cut = random.nextInt(x + 4, right - 4);
            divide(x, z, cut, bottom);
            divide(cut + 1, z, right, bottom);
            partition(true, cut, z, bottom);
        } else {
            int cut = random.nextInt(z + 4, bottom - 4);
            divide(x, z, right, cut);
            divide(x, cut + 1, right, bottom);
            partition(false, cut, x, right);
        }
    }

    private void partition(boolean vertical, int line, int from, int to) {
        for (int i = from; i < to; i++) {
            if (vertical) cells[i][line] = '#';
            else cells[line][i] = '#';
        }
        int count = 1 + (to - from) / 15;
        for (int n = 0; n < count; n++) {
            int a = from + n * (to - from) / count;
            int b = from + (n + 1) * (to - from) / count;
            int width = random.nextInt(1, Math.min(4, b - a));
            int first = random.nextInt(a, b - width + 1);
            for (int i = first; i < first + width; i++) door(vertical, line, i);
        }
    }

    // Убираем также торцы поперечных стен вплотную к проёму.
    private void door(boolean vertical, int line, int offset) {
        for (int j = Math.max(0, line - 1); j <= Math.min(END, line + 1); j++) {
            if (vertical) cells[offset][j] = '.';
            else cells[j][offset] = '.';
        }
    }
}
