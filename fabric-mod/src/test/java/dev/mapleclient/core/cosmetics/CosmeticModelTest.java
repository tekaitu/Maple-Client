package dev.mapleclient.core.cosmetics;

import dev.mapleclient.core.cosmetics.CosmeticModel.Bone;
import dev.mapleclient.core.cosmetics.CosmeticModel.Motion;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class CosmeticModelTest {
    @Test
    void takesThePartsApart() {
        float[] numbers = new float[3 + 4 * 8 + 3 + 8 * 8];
        for (int i = 0; i < numbers.length; i++) numbers[i] = i;
        CosmeticModel model = CosmeticModel.of(new int[] {64, 32, 1, 1, 1, 4, 5, 0, 8}, numbers);
        assertEquals(64, model.width());
        assertEquals(32, model.height());
        assertTrue(model.seeThrough());
        assertTrue(model.has(Motion.CAPE));
        assertFalse(model.has(Motion.PET));
        CosmeticModel.Part cape = model.parts().get(0), leg = model.parts().get(1);
        assertEquals(Bone.BODY, cape.bone);
        assertEquals(2, cape.hingeZ);
        assertEquals(4 * CosmeticModel.STRIDE, cape.corners().length);
        assertEquals(3, cape.corners()[0]);
        assertEquals(Bone.LEFT_LEG, leg.bone);
        assertEquals(35, leg.hingeX);
        assertEquals(38, leg.corners()[0]);
        assertEquals(8 * CosmeticModel.STRIDE, leg.corners().length);
    }

    @Test
    void refusesNumbersThatDoNotFit() {
        assertThrows(IllegalArgumentException.class, () -> CosmeticModel.of(new int[] {64, 32, 0, 0, 0, 4}, new float[40]));
    }
}
