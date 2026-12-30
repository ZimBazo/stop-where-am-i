package swai;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.HashSet;
import java.util.SplittableRandom;
import java.util.zip.CRC32;
import static swai.World.SIZE;

public class Checks {
    private static void check(boolean condition, String error) {
        if (!condition) throw new AssertionError(error);
    }

    public static void main(String[] args) {
        check(World.mix(0x9e3779b97f4a7c15L) == 0xe220a8397b1dcdafL, "Изменилось смешивание");
        var rng = new SplittableRandom(0);
        check(rng.nextLong() == 0xe220a8397b1dcdafL && rng.nextLong() == 0x6e789e6aa1b965f4L
                && rng.nextLong() == 0x06c45d188009454fL, "Изменилась последовательность");
        brokenMap();
        int count = Integer.parseInt(args[0]);
        if (count < 1 || count > 10000) throw new IllegalArgumentException("Допустимо 1–10000 сидов");
        for (boolean summer : new boolean[]{false, true}) {
            sweep(summer, count);
            for (long seed : new long[]{Long.MIN_VALUE, Long.MAX_VALUE, -1, 1847}) {
                for (int radius : new int[]{0, 2}) verify(new World(seed, summer), -12, 7, radius);
            }
        }
    }

    private static void sweep(boolean summer, int count) {
        var distinct = new HashSet<Long>();
        int[] ratios = new int[count];
        for (int i = 0; i < count; i++) {
            World world = new World(i, summer);
            Survey s = verify(world, 0, 0, 1);
            verify(world, i % 7 - 3, i % 11 - 5, 0);
            CRC32 crc = new CRC32();
            for (char[] row : s.cells) crc.update(new String(row).getBytes(StandardCharsets.US_ASCII));
            distinct.add(crc.getValue());
            ratios[i] = s.reachable * 1000 / (s.cells.length * s.cells.length);
            System.out.printf("%s %d %08x %s %s%n", summer ? "лето" : "офис", i,
                    crc.getValue(), s.start, s.goals);
        }
        Arrays.sort(ratios);
        System.err.printf("%s · %d сидов · %d разных карт · проходимо (мин/медиана/макс) %.1f/%.1f/%.1f%%%n",
                summer ? "Пригород" : "Уровень 0", count, distinct.size(), ratios[0]/10.0,
                ratios[count/2]/10.0, ratios[count-1]/10.0);
        check(distinct.size() == count, "Повтор карты или контрольной суммы");
    }

    private static Survey verify(World world, int x, int z, int radius) {
        try {
            char[][] grid = world.window(x, z, radius);
            int n = grid.length;
            check(n == (radius*2 + 1)*SIZE, "Размер окна");
            // Генерируем с юго-востока в обратном порядке, сравниваем каждую строку.
            for (int b = radius; b >= -radius; b--) {
                for (int a = radius; a >= -radius; a--) {
                    char[][] region = world.region(x+a, z+b);
                    int left = (a+radius)*SIZE, top = (b+radius)*SIZE;
                    for (int j = 0; j < SIZE; j++) {
                        check(Arrays.equals(region[j], 0, SIZE, grid[top+j], left, left+SIZE),
                                "Участок зависит от порядка загрузки");
                    }
                    if (left > 0) seam(grid, left, top, true, world.summer());
                    if (top > 0) seam(grid, left, top, false, world.summer());
                }
            }
            Survey s = new Survey(grid, world.summer());
            int sx = s.start.x(), sz = s.start.z();
            check((world.summer() ? "+" : ".l").indexOf(grid[sz][sx]) >= 0, "Опасный старт");
            check(World.open(grid[sz][sx+1]) && World.open(grid[sz][sx-1])
                    && World.open(grid[sz+1][sx]) && World.open(grid[sz-1][sx]), "Старт у стены");
            check(s.goals.size() == (world.summer() ? 1 : 2), "Число выходов");
            var ends = new HashSet<Survey.Point>();
            for (Survey.Goal goal : s.goals) {
                var path = goal.path();
                check(path.size() > 1 && path.get(0).equals(s.start), "Начало пути");
                for (int k = 1; k < path.size(); k++) {
                    var p = path.get(k-1);
                    var q = path.get(k);
                    check(Math.abs(p.x()-q.x()) + Math.abs(p.z()-q.z()) == 1, "Скачок на маршруте");
                    check(World.open(grid[q.z()][q.x()]), "Путь сквозь стену");
                }
                var end = path.get(path.size()-1);
                check(ends.add(end), "Выходы совпали");
                check(!world.summer() || grid[end.z()][end.x()] == 'd', "Нет крыльца");
                if (radius > 0) check(end.x()/SIZE != radius || end.z()/SIZE != radius, "Путь без стыков");
            }
            return s;
        } catch (RuntimeException | AssertionError e) {
            throw new AssertionError(world + " x=" + x + " z=" + z + " r=" + radius, e);
        }
    }

    private static void seam(char[][] grid, int x, int z, boolean vertical, boolean summer) {
        StringBuilder line = new StringBuilder();
        for (int i = 0; i < SIZE; i++) {
            char after = vertical ? grid[z+i][x] : grid[z][x+i];
            char before = vertical ? grid[z+i][x-1] : grid[z-1][x+i];
            check(before == after, "Разрыв границы");
            line.append(after);
        }
        check(line.toString().replace("#", "").equals(summer ? "+===+" : "..."), "Ширина стыка");
        check(line.indexOf(summer ? "+===+" : "...") >= 0, "Разрыв прохода");
    }

    private static void brokenMap() {
        char[][] grid = new World(1847, false).region(0, 0);
        grid[1][1] = '.';
        grid[1][2] = grid[2][1] = '#';
        try {
            new Survey(grid, false);
            throw new AssertionError("Проверка пропустила изолированный пол");
        } catch (IllegalStateException e) {
            check(e.getMessage().startsWith("Недоступная клетка"), "Причина отказа");
        }
    }
}
