package swai;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import static swai.World.SIZE;

/** Маршруты для конкретного окна просмотра. Метки не меняют мир. */
final class Survey {
    record Point(int x, int z) {}
    record Goal(String name, List<Point> path) {}

    final char[][] cells;
    final Point start;
    final List<Goal> goals;
    final int reachable;
    private final int n;
    private final int[] distance;
    private final int[] parent;

    Survey(char[][] cells, boolean summer) {
        this.cells = cells;
        n = cells.length;
        distance = new int[n * n];
        parent = new int[n * n];
        start = spawn(summer);
        reachable = explore();
        if (summer) {
            goals = List.of(route("Дверь в поле", farthest(true, -1)));
        } else {
            int end = corridor();
            goals = List.of(route("Вентиляция", farthest(false, end)), route("Длинный коридор", end));
        }
    }

    private Point spawn(boolean summer) {
        int best = Integer.MAX_VALUE;
        Point point = null;
        for (int z = n/2 - SIZE/2 + 1; z < n/2 + SIZE/2 - 1; z++) {
            for (int x = n/2 - SIZE/2 + 1; x < n/2 + SIZE/2 - 1; x++) {
                int d = Math.abs(x - n/2) + Math.abs(z - n/2);
                if (d >= best || (summer ? cells[z][x] != '+' : ".l".indexOf(cells[z][x]) < 0)) continue;
                if (World.open(cells[z][x-1]) && World.open(cells[z][x+1])
                        && World.open(cells[z-1][x]) && World.open(cells[z+1][x])) {
                    best = d;
                    point = new Point(x,z);
                }
            }
        }
        if (point == null) throw new IllegalStateException("Нет свободного старта");
        return point;
    }

    // Поиск в ширину без диагоналей и без перехода с правого края на левый.
    private int explore() {
        Arrays.fill(distance, -1);
        int[] queue = new int[n*n];
        int first = start.z*n + start.x;
        queue[0] = first;
        distance[first] = 0;
        int count = 1;
        for (int i = 0; i < count; i++) {
            int id = queue[i];
            if (id % n > 0) count = visit(queue, count, id, id-1);
            if (id % n < n-1) count = visit(queue, count, id, id+1);
            if (id >= n) count = visit(queue, count, id, id-n);
            if (id + n < n*n) count = visit(queue, count, id, id+n);
        }
        for (int id = 0; id < n*n; id++) {
            if (distance[id] == -1 && World.open(cells[id/n][id%n])) {
                throw new IllegalStateException("Недоступная клетка " + id%n + ", " + id/n);
            }
        }
        return count;
    }

    private int visit(int[] queue, int count, int from, int to) {
        if (distance[to] == -1 && World.open(cells[to/n][to%n])) {
            parent[to] = from;
            distance[to] = distance[from] + 1;
            queue[count++] = to;
        }
        return count;
    }

    private int farthest(boolean summer, int other) {
        int best = -1;
        for (int z = 2; z < n-2; z++) {
            for (int x = 2; x < n-2; x++) {
                int id = z*n+x;
                if (distance[id] <= 0 || (best != -1 && distance[id] <= distance[best])) continue;
                if (other >= 0 && Math.abs(x - other % n) + Math.abs(z - other / n) < 10) continue;
                if (summer ? cells[z][x] == 'd' : x < n/3 &&
                        (cells[z-1][x] == '#' || cells[z+1][x] == '#' ||
                         cells[z][x-1] == '#' || cells[z][x+1] == '#')) best = id;
            }
        }
        return best;
    }

    // Край прямого прохода длиной во весь восточный участок.
    private int corridor() {
        int left = n - SIZE, top = (n - SIZE)/2;
        int best = -1;
        for (int line = 2; line < SIZE-2; line++) {
            for (int stride : new int[]{1, n}) {
                int first = (top + (stride == 1 ? line : 1))*n + left + (stride == 1 ? 1 : line);
                int length = 0;
                while (length < SIZE-2 && distance[first + length*stride] >= 0) length++;
                if (length != SIZE-2) continue;
                int end = first + (length-3)*stride;
                if (best == -1 || distance[end] > distance[best]) best = end;
            }
        }
        return best;
    }

    private Goal route(String name, int id) {
        if (id < 0 || distance[id] <= 0) throw new IllegalStateException("Нет пути к цели «" + name + "»");
        var path = new ArrayList<Point>();
        while (distance[id] != 0) {
            path.add(new Point(id % n, id / n));
            id = parent[id];
        }
        path.add(start);
        Collections.reverse(path);
        return new Goal(name, List.copyOf(path));
    }
}
