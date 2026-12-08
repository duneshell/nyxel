package dev.apex.misc;

import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.util.zip.DataFormatException;
import java.util.zip.Inflater;

public final class FastPng {
    private FastPng() {}

    public static BufferedImage decode(byte[] d) {
        try {
            return decode0(d);
        } catch (Throwable t) {
            return null;
        }
    }

    private static int i32(byte[] d, int p) {
        return (d[p] & 255) << 24
                | (d[p + 1] & 255) << 16
                | (d[p + 2] & 255) << 8
                | (d[p + 3] & 255);
    }

    private static BufferedImage decode0(byte[] d) throws DataFormatException {
        if (d.length < 45 || d[0] != (byte) 0x89 || d[1] != 'P' || d[2] != 'N' || d[3] != 'G') {
            return null;
        }
        int w = 0, h = 0, depth = 0, type = -1, interlace = 0;
        byte[] plte = null;
        byte[] trns = null;
        byte[] idat = null;
        int idatLen = 0;
        int p = 8;
        boolean sawHeader = false;
        while (p + 12 <= d.length) {
            int len = i32(d, p);
            int ct = i32(d, p + 4);
            int body = p + 8;
            if (len < 0 || body + len + 4 > d.length) {
                return null;
            }
            switch (ct) {
                case 0x49484452:
                    if (len != 13) {
                        return null;
                    }
                    w = i32(d, body);
                    h = i32(d, body + 4);
                    depth = d[body + 8] & 255;
                    type = d[body + 9] & 255;
                    interlace = d[body + 12] & 255;
                    sawHeader = true;
                    break;
                case 0x504C5445:
                    plte = java.util.Arrays.copyOfRange(d, body, body + len);
                    break;
                case 0x74524E53:
                    trns = java.util.Arrays.copyOfRange(d, body, body + len);
                    break;
                case 0x49444154:
                    if (idat == null) {
                        idat = new byte[Math.max(len, 1024)];
                    }
                    if (idatLen + len > idat.length) {
                        idat =
                                java.util.Arrays.copyOf(
                                        idat, Math.max(idat.length * 2, idatLen + len));
                    }
                    System.arraycopy(d, body, idat, idatLen, len);
                    idatLen += len;
                    break;
                case 0x49454E44:
                    p = d.length;
                    continue;
                default:
            }
            p = body + len + 4;
        }
        if (!sawHeader
                || idat == null
                || depth != 8
                || interlace != 0
                || w <= 0
                || h <= 0
                || (long) w * h > (1 << 24)
                || (type != 2 && type != 3 && type != 6)) {
            return null;
        }
        if (type == 3 && (plte == null || plte.length < 3)) {
            return null;
        }
        final int bpp = type == 6 ? 4 : (type == 2 ? 3 : 1);
        final int stride = w * bpp;
        byte[] raw = new byte[(stride + 1) * h];
        Inflater inf = new Inflater();
        try {
            inf.setInput(idat, 0, idatLen);
            int off = 0;
            while (off < raw.length) {
                int n = inf.inflate(raw, off, raw.length - off);
                if (n == 0 && (inf.finished() || inf.needsInput() || inf.needsDictionary())) {
                    break;
                }
                off += n;
            }
            if (off != raw.length) {
                return null;
            }
        } finally {
            inf.end();
        }

        for (int y = 0; y < h; y++) {
            final int row = y * (stride + 1);
            final int f = raw[row] & 255;
            final int cur = row + 1;
            final int prev = y == 0 ? -1 : cur - (stride + 1);
            switch (f) {
                case 0:
                    break;
                case 1:
                    for (int i = bpp; i < stride; i++) {
                        raw[cur + i] += raw[cur + i - bpp];
                    }
                    break;
                case 2:
                    if (prev >= 0) {
                        for (int i = 0; i < stride; i++) {
                            raw[cur + i] += raw[prev + i];
                        }
                    }
                    break;
                case 3:
                    for (int i = 0; i < stride; i++) {
                        int a = i >= bpp ? raw[cur + i - bpp] & 255 : 0;
                        int b = prev >= 0 ? raw[prev + i] & 255 : 0;
                        raw[cur + i] += (byte) ((a + b) >> 1);
                    }
                    break;
                case 4:
                    for (int i = 0; i < stride; i++) {
                        int a = i >= bpp ? raw[cur + i - bpp] & 255 : 0;
                        int b = prev >= 0 ? raw[prev + i] & 255 : 0;
                        int c = (i >= bpp && prev >= 0) ? raw[prev + i - bpp] & 255 : 0;
                        int pp = a + b - c;
                        int pa = Math.abs(pp - a), pb = Math.abs(pp - b), pc = Math.abs(pp - c);
                        int pr = (pa <= pb && pa <= pc) ? a : (pb <= pc ? b : c);
                        raw[cur + i] += (byte) pr;
                    }
                    break;
                default:
                    return null;
            }
        }

        BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        int[] px = ((DataBufferInt) img.getRaster().getDataBuffer()).getData();
        if (type == 6) {
            for (int y = 0, o = 0; y < h; y++) {
                int s = y * (stride + 1) + 1;
                for (int x = 0; x < w; x++, s += 4) {
                    px[o++] =
                            (raw[s + 3] & 255) << 24
                                    | (raw[s] & 255) << 16
                                    | (raw[s + 1] & 255) << 8
                                    | (raw[s + 2] & 255);
                }
            }
        } else if (type == 2) {
            int kr = -1, kg = -1, kb = -1;
            if (trns != null && trns.length >= 6) {
                kr = trns[1] & 255;
                kg = trns[3] & 255;
                kb = trns[5] & 255;
            }
            for (int y = 0, o = 0; y < h; y++) {
                int s = y * (stride + 1) + 1;
                for (int x = 0; x < w; x++, s += 3) {
                    int r = raw[s] & 255, g = raw[s + 1] & 255, b = raw[s + 2] & 255;
                    int a = (r == kr && g == kg && b == kb) ? 0 : 255;
                    px[o++] = a << 24 | r << 16 | g << 8 | b;
                }
            }
        } else {
            int n = plte.length / 3;
            int[] pal = new int[256];
            for (int i = 0; i < 256; i++) {
                if (i < n) {
                    int a = (trns != null && i < trns.length) ? trns[i] & 255 : 255;
                    pal[i] =
                            a << 24
                                    | (plte[i * 3] & 255) << 16
                                    | (plte[i * 3 + 1] & 255) << 8
                                    | (plte[i * 3 + 2] & 255);
                } else {
                    pal[i] = 0xFF000000;
                }
            }
            for (int y = 0, o = 0; y < h; y++) {
                int s = y * (stride + 1) + 1;
                for (int x = 0; x < w; x++) {
                    px[o++] = pal[raw[s++] & 255];
                }
            }
        }
        return img;
    }
}
