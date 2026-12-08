package dev.apex.terrain;

import java.nio.IntBuffer;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL30;
import org.lwjgl.opengl.GLContext;

final class GpuMesher {
    private static final int CELLS = 20 * 20 * 20;
    static final int BATCH = 24;
    private static final int CELL_BYTES = CELLS * 16, PARAM_INTS = 16, PER = 24576;

    static final String SOURCE =
            "#version 430\n"
                    + "layout(local_size_x = 64) in;\n"
                    + "layout(std430, binding = 0) buffer OutQuads { uvec4 outv[]; };\n"
                    + "layout(std430, binding = 1) readonly buffer Cells { uvec4 cells[]; };\n"
                    + "layout(std430, binding = 2) readonly buffer Tpl { uint tpl[]; };\n"
                    + "layout(std430, binding = 3) buffer Counter { uint counter[]; };\n"
                    + "layout(std430, binding = 4) readonly buffer Params { int prm[]; };\n"
                    + "uniform uint uSections;\n"
                    + "uint cellBase;\n"
                    + "const int N = 20;\n"
                    + "const ivec3 DIR[6] = ivec3[6](ivec3(0,-1,0), ivec3(0,1,0), ivec3(0,0,-1), ivec3(0,0,1), ivec3(-1,0,0), ivec3(1,0,0));\n"
                    + "const int FACING[6] = int[6](4, 1, 5, 2, 3, 0);\n"
                    + "const int CORN[24] = int[24](4,5,2,3, 5,4,2,3, 1,0,5,4, 4,5,0,1, 1,0,2,3, 0,1,2,3);\n"
                    + "const int REMAP[24] = int[24](0,1,2,3, 2,3,0,1, 3,0,1,2, 0,1,2,3, 3,0,1,2, 1,2,3,0);\n"
                    + "uint idx(ivec3 p) { return cellBase + uint(((p.y + 2) * N + (p.z + 2)) * N + p.x + 2); }\n"
                    + "uint light(ivec3 p) { return cells[idx(p)].x; }\n"
                    + "float ao(ivec3 p) { return uintBitsToFloat(cells[idx(p)].z); }\n"
                    + "bool translucent(ivec3 p) { return (cells[idx(p)].y & 0x20000u) != 0u; }\n"
                    + "int pbg;\n"
                    + "// the run axis of merged faces: x for faces looking along y or z, z for faces looking along x; the other in-plane axis\n"
                    + "ivec3 runAxis(int d) { return (d >> 1) == 2 ? ivec3(0, 0, 1) : ivec3(1, 0, 0); }\n"
                    + "ivec3 otherAxis(int d) { return (d >> 1) == 0 ? ivec3(0, 0, 1) : ivec3(0, 1, 0); }\n"
                    + "// a face that can be part of a merged quad: shown, one quad, a unit-sized template, and (with shading) the same light and shade\n"
                    + "// in the whole 3x3 around the cell in front of it, so that all four corners come out equal. CubeFaces counts with the same rule.\n"
                    + "bool mrg(ivec3 q, int d) {\n"
                    + "  uvec4 c = cells[idx(q)];\n"
                    + "  uint cl = c.y & 0xFFFFu;\n"
                    + "  if (cl == 0u) return false;\n"
                    + "  ivec3 nq = q + DIR[d];\n"
                    + "  if ((cells[idx(nq)].y & 0x10000u) != 0u) return false;\n"
                    + "  uint tb = (cl * 6u + uint(d)) * 64u;\n"
                    + "  if ((tpl[tb + 28u] & 9u) != 9u || (tpl[tb + 60u] & 1u) != 0u) return false;\n"
                    + "  if (prm[pbg + 1] != 0) {\n"
                    + "    uvec4 c0 = cells[idx(nq)];\n"
                    + "    ivec3 t1 = runAxis(d), t2 = otherAxis(d);\n"
                    + "    for (int i = -1; i <= 1; i++) {\n"
                    + "      for (int j = -1; j <= 1; j++) {\n"
                    + "        uvec4 c1 = cells[idx(nq + t1 * i + t2 * j)];\n"
                    + "        if (c1.x != c0.x || c1.z != c0.z || (c1.y & 0x20000u) != 0u) return false;\n"
                    + "      }\n"
                    + "    }\n"
                    + "  }\n"
                    + "  return true;\n"
                    + "}\n"
                    + "// two merge-able faces that come out the same: same class and tint, same light (and shade) in front\n"
                    + "bool same(ivec3 p, ivec3 q, int d) {\n"
                    + "  uvec4 a = cells[idx(p)], b = cells[idx(q)];\n"
                    + "  if ((a.y & 0xFFFFu) != (b.y & 0xFFFFu) || a.w != b.w) return false;\n"
                    + "  uvec4 na = cells[idx(p + DIR[d])], nb = cells[idx(q + DIR[d])];\n"
                    + "  return na.x == nb.x && (prm[pbg + 1] == 0 || na.z == nb.z);\n"
                    + "}\n"
                    + "uint blend4(uint i, uint j, uint k, uint l) {\n"
                    + "  if (i == 0u) i = l;\n"
                    + "  if (j == 0u) j = l;\n"
                    + "  if (k == 0u) k = l;\n"
                    + "  return ((i + j + k + l) >> 2) & 0x00FF00FFu;\n"
                    + "}\n"
                    + "uint enc(float v) { return uint(clamp(floor((v + 4.0) * 2048.0 + 0.5), 0.0, 65535.0)); }\n"
                    + "uint encUv(float v) { return uint(clamp(floor(v * 65535.0 + 0.5), 0.0, 65535.0)); }\n"
                    + "uint mulc(uint k, float f, float g, float h) {\n"
                    + "  precise float fl = float(k & 0xFFu) * f;\n"
                    + "  precise float fm = float((k >> 8) & 0xFFu) * g;\n"
                    + "  precise float fn = float((k >> 16) & 0xFFu) * h;\n"
                    + "  uint l = uint(fl);\n"
                    + "  uint m = uint(fm);\n"
                    + "  uint n = uint(fn);\n"
                    + "  return (k & 0xFF000000u) | (n << 16) | (m << 8) | l;\n"
                    + "}\n"
                    + "void main() {\n"
                    + "  uint gall = gl_GlobalInvocationID.x;\n"
                    + "  if (gall >= uSections * 24576u) return;\n"
                    + "  uint sec = gall / 24576u;\n"
                    + "  uint gid = gall - sec * 24576u;\n"
                    + "  cellBase = sec * 8000u;\n"
                    + "  int pb = int(sec) * 16;\n"
                    + "  uint ci = gid / 6u;\n"
                    + "  int d = int(gid - ci * 6u);\n"
                    + "  ivec3 p = ivec3(int(ci & 15u), int(ci >> 8), int((ci >> 4) & 15u));\n"
                    + "  uvec4 me = cells[idx(p)];\n"
                    + "  uint cls = me.y & 0xFFFFu;\n"
                    + "  if (cls == 0u) return;\n"
                    + "  ivec3 n = p + DIR[d];\n"
                    + "  if ((cells[idx(n)].y & 0x10000u) != 0u) return;\n"
                    + "  uint tb = (cls * 6u + uint(d)) * 64u;\n"
                    + "  uint fl0 = tpl[tb + 28u], fl1 = tpl[tb + 60u];\n"
                    + "  int k = int(fl0 & 1u) + int(fl1 & 1u);\n"
                    + "  if (k == 0) return;\n"
                    + "  pbg = pb;\n"
                    + "  int run = 1;\n"
                    + "  if (prm[pb + 14] != 0 && k == 1 && mrg(p, d)) {\n"
                    + "    ivec3 e = runAxis(d);\n"
                    + "    int pc = (d >> 1) == 2 ? p.z : p.x;\n"
                    + "    if (pc > 0 && mrg(p - e, d) && same(p, p - e, d)) return;\n"
                    + "    for (int i = 1; pc + i < 16; i++) {\n"
                    + "      ivec3 q = p + e * i;\n"
                    + "      if (!(mrg(q, d) && same(p, q, d))) break;\n"
                    + "      run++;\n"
                    + "    }\n"
                    + "  }\n"
                    + "  int fc = FACING[d];\n"
                    + "  uint at = atomicAdd(counter[sec * 6u + uint(fc)], uint(k));\n"
                    + "  if (at + uint(k) > uint(prm[pb + 8 + fc])) return;\n"
                    + "  bool smoothLit = prm[pb + 1] != 0 && ((fl0 | fl1) & 4u) != 0u;\n"
                    + "  float bri[4];\n"
                    + "  uint lm[4];\n"
                    + "  if (smoothLit) {\n"
                    + "    ivec3 o0 = DIR[CORN[d * 4]], o1 = DIR[CORN[d * 4 + 1]], o2 = DIR[CORN[d * 4 + 2]], o3 = DIR[CORN[d * 4 + 3]];\n"
                    + "    ivec3 dd = DIR[d];\n"
                    + "    ivec3 q3 = n + o0, q4 = n + o1, q5 = n + o2, q6 = n + o3;\n"
                    + "    uint i = light(q3), j = light(q4), kk = light(q5), l = light(q6);\n"
                    + "    float f = ao(q3), g = ao(q4), h = ao(q5), m = ao(q6);\n"
                    + "    bool bl = translucent(q3 + dd), bl2 = translucent(q4 + dd), bl3 = translucent(q5 + dd), bl4 = translucent(q6 + dd);\n"
                    + "    float nn, pp, rr, tt;\n"
                    + "    uint o, q, ss, u;\n"
                    + "    if (!bl3 && !bl) { nn = f; o = i; } else { ivec3 a = q3 + o2; nn = ao(a); o = light(a); }\n"
                    + "    if (!bl4 && !bl) { pp = f; q = i; } else { ivec3 a = q3 + o3; pp = ao(a); q = light(a); }\n"
                    + "    if (!bl3 && !bl2) { rr = g; ss = j; } else { ivec3 a = q4 + o2; rr = ao(a); ss = light(a); }\n"
                    + "    if (!bl4 && !bl2) { tt = g; u = j; } else { ivec3 a = q4 + o3; tt = ao(a); u = light(a); }\n"
                    + "    uint v = light(n);\n"
                    + "    float w = ao(n);\n"
                    + "    precise float bx = (m + f + pp + w) * 0.25, by = (h + f + nn + w) * 0.25, bz = (h + g + rr + w) * 0.25, ba = (m + g + tt + w) * 0.25;\n"
                    + "    int r0 = REMAP[d * 4], r1 = REMAP[d * 4 + 1], r2 = REMAP[d * 4 + 2], r3 = REMAP[d * 4 + 3];\n"
                    + "    lm[r0] = blend4(l, i, q, v); lm[r1] = blend4(kk, i, o, v); lm[r2] = blend4(kk, j, ss, v); lm[r3] = blend4(l, j, u, v);\n"
                    + "    bri[r0] = bx; bri[r1] = by; bri[r2] = bz; bri[r3] = ba;\n"
                    + "  } else {\n"
                    + "    uint fl = light(n);\n"
                    + "    lm[0] = fl; lm[1] = fl; lm[2] = fl; lm[3] = fl;\n"
                    + "    bri[0] = 1.0; bri[1] = 1.0; bri[2] = 1.0; bri[3] = 1.0;\n"
                    + "  }\n"
                    + "  float tr = float((me.w >> 16) & 0xFFu) / 255.0, tg = float((me.w >> 8) & 0xFFu) / 255.0, tbl = float(me.w & 0xFFu) / 255.0;\n"
                    + "  uint slot = 0u;\n"
                    + "  for (uint s = 0u; s < 2u; s++) {\n"
                    + "    uint t0 = tb + s * 32u;\n"
                    + "    uint fl = tpl[t0 + 28u];\n"
                    + "    if ((fl & 1u) == 0u) continue;\n"
                    + "    uint qi = uint(prm[pb] + prm[pb + 2 + fc]) + at + slot;\n"
                    + "    slot++;\n"
                    + "    for (int vx = 0; vx < 4; vx++) {\n"
                    + "      uint t = t0 + uint(vx) * 7u;\n"
                    + "      float tx = uintBitsToFloat(tpl[t]), tz = uintBitsToFloat(tpl[t + 2u]);\n"
                    + "      float px = tx + float(p.x);\n"
                    + "      float py = uintBitsToFloat(tpl[t + 1u]) + float(p.y);\n"
                    + "      float pz = tz + float(p.z);\n"
                    + "      if (run > 1) {\n"
                    + "        if ((d >> 1) == 2) { if (tz > 0.5) pz += float(run - 1); } else if (tx > 0.5) px += float(run - 1);\n"
                    + "      }\n"
                    + "      uint col = tpl[t + 3u];\n"
                    + "      float uu = uintBitsToFloat(tpl[t + 4u]), vv = uintBitsToFloat(tpl[t + 5u]);\n"
                    + "      float br = bri[vx];\n"
                    + "      if ((fl & 2u) != 0u) {\n"
                    + "        precise float mr = br * tr, mg = br * tg, mb = br * tbl;\n"
                    + "        if (smoothLit) col = mulc(col, mr, mg, mb); else col = mulc(col, tr, tg, tbl);\n"
                    + "      } else if (smoothLit) {\n"
                    + "        col = mulc(col, br, br, br);\n"
                    + "      }\n"
                    + "      if (run > 1) col = (col & 0x00FFFFFFu) | ((((fl & 16u) != 0u) ? uint((run - 1) << 4) : uint(run - 1)) << 24);\n"
                    + "      uint lv = lm[vx];\n"
                    + "      outv[qi * 4u + uint(vx)] = uvec4(enc(px) | (enc(py) << 16),\n"
                    + "          enc(pz) | (min(255u, lv & 0xFFFFu) << 16) | (min(255u, lv >> 16) << 24),\n"
                    + "          col, encUv(uu) | (encUv(vv) << 16));\n"
                    + "    }\n"
                    + "  }\n"
                    + "}\n";

    private static final IntBuffer ZEROS = Gpu.ints(BATCH * 6);
    private final int program, cellBuf, tplBuf, counterBuf, paramBuf;
    private final int uSections;
    private int tplVersion = -1, tplCap;
    private IntBuffer tplStage = Gpu.ints(1024);
    private final IntBuffer paramStage = Gpu.ints(BATCH * PARAM_INTS);
    private final Staging staging;
    private int batch;
    boolean pending;

    static boolean supported() {
        return GLContext.getCapabilities().OpenGL43 && Staging.supported();
    }

    GpuMesher(Arena arena) {
        if (!supported() || arena.staging() == null) {
            throw new IllegalStateException("OpenGL 4.4 is needed for GPU meshing");
        }
        staging = arena.staging();
        program = Gpu.program("gpu-mesher", null, null, SOURCE);
        uSections = GL20.glGetUniformLocation(program, "uSections");
        cellBuf = GL15.glGenBuffers();
        tplBuf = GL15.glGenBuffers();
        counterBuf = GL15.glGenBuffers();
        paramBuf = GL15.glGenBuffers();
        GL15.glBindBuffer(Gpu.SSBO, cellBuf);
        GL15.glBufferData(Gpu.SSBO, (long) BATCH * CELL_BYTES, Gpu.DYNAMIC);
        GL15.glBindBuffer(Gpu.SSBO, counterBuf);
        GL15.glBufferData(Gpu.SSBO, (long) BATCH * 6L * 4L, Gpu.DYNAMIC);
        GL15.glBindBuffer(Gpu.SSBO, paramBuf);
        GL15.glBufferData(Gpu.SSBO, (long) BATCH * PARAM_INTS * 4L, Gpu.DYNAMIC);
        GL15.glBindBuffer(Gpu.SSBO, 0);
    }

    private void syncTemplates() {
        if (GpuClasses.version() == tplVersion) {
            return;
        }
        final int[] n = new int[1];
        final int v = GpuClasses.version();
        final int[] data = GpuClasses.snapshot(n);
        final int len = Math.max(data.length, 4);
        GL15.glBindBuffer(Gpu.SSBO, tplBuf);
        if (len > tplCap) {
            tplCap = Math.max(len + len / 2, 4096);
            GL15.glBufferData(Gpu.SSBO, (long) tplCap * 4L, Gpu.DYNAMIC);
        }
        if (staging.put(tplBuf, 0L, data, 0, data.length) != Staging.OK) {
            if (tplStage.capacity() < len) {
                tplStage = Gpu.ints(Integer.highestOneBit(len - 1) << 1);
            }
            tplStage.clear();
            tplStage.put(data).flip();
            GL15.glBufferSubData(Gpu.SSBO, 0L, tplStage);
        }
        GL15.glBindBuffer(Gpu.SSBO, 0);
        tplVersion = v;
    }

    boolean room() {
        return batch < BATCH;
    }

    int queued() {
        return batch;
    }

    boolean add(int page, int[] cells, int[] first, int[] count, boolean ao, boolean merge) {
        if (staging.put(cellBuf, (long) batch * CELL_BYTES, cells, 0, CELLS * 4) != Staging.OK) {
            return false;
        }
        paramStage.position(batch * PARAM_INTS);
        paramStage.put(page * Arena.PAGE_QUADS).put(ao ? 1 : 0);
        for (int i = 0; i < 6; i++) {
            paramStage.put(first[i]);
        }
        for (int i = 0; i < 6; i++) {
            paramStage.put(count[i]);
        }
        paramStage.put(merge ? 1 : 0).put(0);
        batch++;
        return true;
    }

    void flush(Arena arena) {
        if (batch == 0) {
            return;
        }
        final int n = batch;
        batch = 0;
        syncTemplates();
        paramStage.position(0).limit(n * PARAM_INTS);
        GL15.glBindBuffer(Gpu.SSBO, paramBuf);
        GL15.glBufferSubData(Gpu.SSBO, 0L, paramStage);
        paramStage.clear();
        ZEROS.clear();
        ZEROS.limit(n * 6);
        GL15.glBindBuffer(Gpu.SSBO, counterBuf);
        GL15.glBufferSubData(Gpu.SSBO, 0L, ZEROS);
        GL15.glBindBuffer(Gpu.SSBO, 0);
        ZEROS.clear();
        GL20.glUseProgram(program);
        GL30.glBindBufferBase(Gpu.SSBO, 0, arena.vertBuf);
        GL30.glBindBufferBase(Gpu.SSBO, 1, cellBuf);
        GL30.glBindBufferBase(Gpu.SSBO, 2, tplBuf);
        GL30.glBindBufferBase(Gpu.SSBO, 3, counterBuf);
        GL30.glBindBufferBase(Gpu.SSBO, 4, paramBuf);
        GL30.glUniform1ui(uSections, n);
        dev.apex.gl.Brk.dispatch(n * PER / 64, 1, 1);
        GL20.glUseProgram(0);
        for (int i = 0; i < 5; i++) {
            GL30.glBindBufferBase(Gpu.SSBO, i, 0);
        }
        dev.apex.gl.Brk.barrier(0x2000 | 0x8 | 0x1 | 0x200 | 0x1000);
        pending = false;
    }

    void barrier() {
        if (pending) {
            dev.apex.gl.Brk.barrier(0x2000 | 0x8 | 0x1 | 0x200);
            pending = false;
        }
    }

    void delete() {
        GL20.glDeleteProgram(program);
        dev.apex.gl.Del.buffer(cellBuf);
        dev.apex.gl.Del.buffer(tplBuf);
        dev.apex.gl.Del.buffer(counterBuf);
        dev.apex.gl.Del.buffer(paramBuf);
    }
}
