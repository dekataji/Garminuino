package sky4s.garminhud.hud;

/**
 * Pure HUD packet framing, split out of GarminHUD for golden-packet tests.
 * Frame: 10 7B <len+6> <len> 00 00 00 55 15 <payload> <crc> 10 03.
 * CRC = (-(0xeb + len + len + sum of payload)) & 0xff.
 * A 0x10 byte in the payload, or a payload length of 0x0a, is escaped by
 * repeating 0x10. Escaped bytes do not count into the CRC.
 */
final class HudPacketFramer {
    private HudPacketFramer() {
    }

    static char[] frame(char[] payload) {
        int nLen = payload.length;
        char[] sendBuf = new char[255];
        int len = 0;
        int stuffingCount = 0;

        sendBuf[len++] = 0x10;
        sendBuf[len++] = 0x7b;
        sendBuf[len++] = (char) (nLen + 6);
        if (nLen == 0xa) {
            sendBuf[len++] = 0x10;
            stuffingCount++;
        }
        sendBuf[len++] = (char) nLen;
        sendBuf[len++] = 0x00;
        sendBuf[len++] = 0x00;
        sendBuf[len++] = 0x00;
        sendBuf[len++] = 0x55;
        sendBuf[len++] = 0x15;

        for (char c : payload) {
            sendBuf[len++] = c;
            if (c == 0x10) {
                sendBuf[len++] = 0x10;
                stuffingCount++;
            }
        }

        int nCrc = 0;
        for (int i = 1; i < len; i++) {
            nCrc += sendBuf[i];
        }
        nCrc -= stuffingCount * 0x10;

        sendBuf[len++] = (char) ((-nCrc) & 0xff);
        sendBuf[len++] = 0x10;
        sendBuf[len++] = 0x03;

        char[] packet = new char[len];
        System.arraycopy(sendBuf, 0, packet, 0, len);
        return packet;
    }

    /** Brightness uses its own short frame: 10 0F 02 <value> 00 <crc> 10 03. */
    static char[] brightnessFrame(int brightness) {
        char[] sendBuf = new char[8];
        int len = 0;

        sendBuf[len++] = 0x10;
        sendBuf[len++] = 0x0f;
        sendBuf[len++] = 0x02;
        sendBuf[len++] = (char) brightness;
        sendBuf[len++] = 0x00;

        int nCrc = 0;
        for (int i = 1; i < len; i++) {
            nCrc += sendBuf[i];
        }

        sendBuf[len++] = (char) ((-nCrc) & 0xff);
        sendBuf[len++] = 0x10;
        sendBuf[len++] = 0x03;
        return sendBuf;
    }
}
