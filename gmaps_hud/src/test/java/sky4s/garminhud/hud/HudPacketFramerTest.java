package sky4s.garminhud.hud;

import static org.junit.Assert.assertArrayEquals;

import org.junit.Test;

/**
 * Golden packets for the HUD wire format. Expected bytes come from the
 * documented frame (ARCHITECTS.md): 10 7B <len+6> <len> 00 00 00 55 15
 * <payload> <crc> 10 03, CRC = (-(0xeb + len + len + sum payload)) & 0xff.
 */
public class HudPacketFramerTest {
    @Test
    public void cameraIconOn() {
        assertArrayEquals(
                chars(0x10, 0x7b, 0x08, 0x02, 0x00, 0x00, 0x00, 0x55, 0x15,
                        0x04, 0x01, 0x0c, 0x10, 0x03),
                HudPacketFramer.frame(chars(0x04, 0x01)));
    }

    @Test
    public void payloadEscapeByteIsStuffed() {
        // 0x10 in the payload repeats. The repeat stays out of the CRC.
        assertArrayEquals(
                chars(0x10, 0x7b, 0x07, 0x01, 0x00, 0x00, 0x00, 0x55, 0x15,
                        0x10, 0x10, 0x03, 0x10, 0x03),
                HudPacketFramer.frame(chars(0x10)));
    }

    @Test
    public void lengthTenStuffsTheLengthByte() {
        // clearSpeedAndWarning payload: 10 bytes, so len+6 is 0x10 and the
        // length byte itself gets an escape repeat after it.
        assertArrayEquals(
                chars(0x10, 0x7b, 0x10, 0x10, 0x0a, 0x00, 0x00, 0x00, 0x55, 0x15,
                        0x06, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00,
                        0xfb, 0x10, 0x03),
                HudPacketFramer.frame(
                        chars(0x06, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00)));
    }

    @Test
    public void emptyPayload() {
        assertArrayEquals(
                chars(0x10, 0x7b, 0x06, 0x00, 0x00, 0x00, 0x00, 0x55, 0x15,
                        0x15, 0x10, 0x03),
                HudPacketFramer.frame(new char[0]));
    }

    @Test
    public void brightnessFrame() {
        assertArrayEquals(
                chars(0x10, 0x0f, 0x02, 0x05, 0x00, 0xea, 0x10, 0x03),
                HudPacketFramer.brightnessFrame(5));
        assertArrayEquals(
                chars(0x10, 0x0f, 0x02, 0x00, 0x00, 0xef, 0x10, 0x03),
                HudPacketFramer.brightnessFrame(0));
    }

    @Test
    public void brightnessEscapeValueIsNotStuffed() {
        // Pins current wire behaviour: brightness 0x10 goes out unescaped.
        // Change this only with device proof that the HUD wants stuffing here.
        assertArrayEquals(
                chars(0x10, 0x0f, 0x02, 0x10, 0x00, 0xdf, 0x10, 0x03),
                HudPacketFramer.brightnessFrame(0x10));
    }

    private static char[] chars(int... values) {
        char[] out = new char[values.length];
        for (int i = 0; i < values.length; i++) {
            out[i] = (char) values[i];
        }
        return out;
    }
}
