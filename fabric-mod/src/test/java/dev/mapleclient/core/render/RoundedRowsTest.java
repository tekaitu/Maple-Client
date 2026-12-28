package dev.mapleclient.core.render;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RoundedRowsTest {
    private static List<int[]> rows(int width, int height, float radius) {
        List<int[]> rows = new ArrayList<>();
        RoundedRows.of(width, height, radius, (inset, start, end) -> rows.add(new int[] {inset, start, end}));
        return rows;
    }

    @Test
    void aSquareCornerIsOneRow() {
        List<int[]> rows = rows(40, 20, 0);
        assertEquals(1, rows.size());
        assertEquals("[0, 0, 20]", java.util.Arrays.toString(rows.get(0)));
    }

    @Test
    void rowsStayInsideTheRoundedShapeAndAreSymmetric() {
        int width = 120, height = 60;
        float radius = 18;
        int middle = 0;
        List<int[]> rows = rows(width, height, radius);
        for (int[] row : rows) {
            if (row[0] == 0) middle = row[2] - row[1];
            for (int y : new int[] {row[1], row[2]}) {
                double dy = Math.max(0, Math.max(radius - y, y - (height - radius))), dx = Math.max(0, radius - row[0]);
                assertTrue(Math.hypot(dx, dy) <= radius + 1e-3, "row at " + y);
            }
        }
        assertEquals(24, middle);
        for (int i = 0; i < rows.size(); i++) {
            int[] top = rows.get(i), bottom = rows.get(rows.size() - 1 - i);
            assertEquals(top[0], bottom[0]);
            assertEquals(top[1], height - bottom[2]);
        }
    }

    @Test
    void aRadiusLargerThanTheShapeStillFits() {
        for (int[] row : rows(30, 10, 50)) assertTrue(row[0] <= 5);
        assertEquals(0, rows(0, 0, 4).size());
    }
}
