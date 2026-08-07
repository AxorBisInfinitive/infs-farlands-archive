#include <stdio.h>
#include <stdint.h>
#include <assert.h>

/* ---------- 原始 H ---------- */
static uint64_t H(uint32_t x)
{
    uint64_t v = x;
    v *= 0xff51afd7ed558ccdULL;
    v ^= v >> 33;
    v *= 0xc4ceb9fe1a85ec53ULL;
    v ^= v >> 33;
    return v;
}

/* ---------- 模 2^64 乘法逆元 ---------- */
static uint64_t modinv64(uint64_t a)
{
    uint64_t inv = 1;
    for (int i = 0; i < 63; i++)
        inv *= (2 - a * inv);
    return inv;
}

/* ---------- 逆右移异或 ---------- */
static uint64_t unshift_xor(uint64_t v, int shift)
{
    uint64_t x = v;
    for (int s = shift; s < 64; s <<= 1)
        x ^= x >> s;
    return x;
}

/* ---------- 逆函数 ---------- */
static int inverse_H(uint64_t y, uint32_t *out)
{
    uint64_t v = y;
    v = unshift_xor(v, 33);
    uint64_t inv2 = modinv64(0xc4ceb9fe1a85ec53ULL);
    v *= inv2;
    v = unshift_xor(v, 33);
    uint64_t inv1 = modinv64(0xff51afd7ed558ccdULL);
    v *= inv1;
    if (v >> 32)
        return 0;
    *out = (uint32_t)v;
    return 1;
}

int main()
{
    printf("=== Phase 1: Exhaustively verify inverse_H for all 2^32 inputs ===\n");
    uint64_t limit = 1ULL << 32;
    for (uint64_t x = 0; x < limit; x++)
    {
        uint32_t ix = (uint32_t)x;
        uint64_t y = H(ix);
        uint32_t recovered;
        if (!inverse_H(y, &recovered) || recovered != ix)
        {
            printf("FAIL at x = %u\n", ix);
            return 1;
        }
        if ((x & 0x0FFFFFFF) == 0)
        {
            printf("  progress: %.1f%%\r", (double)x / (double)limit * 100.0);
            fflush(stdout);
        }
    }
    printf("\nAll 2^32 inputs passed. inverse_H is correct.\n\n");

    /* ---------- Phase 2: Test all candidate Deltas ---------- */
    printf("=== Phase 2: Check all 9 candidate Deltas ===\n");
    uint32_t vals[3] = {0x00000000, 0xFFFFFFFF, 0x80000000};
    const char *names[3] = {"0", "0xFFFFFFFF", "0x80000000"};

    int all_clear = 1;
    for (int i = 0; i < 3; i++)
    {
        for (int j = 0; j < 3; j++)
        {
            uint64_t delta = ((uint64_t)vals[i] << 32) | vals[j];
            if (delta == 0)
                continue;

            uint32_t out;
            if (inverse_H(delta, &out))
            {
                printf("Delta = (%-11s << 32) | %-11s = 0x%016llx  IS IN IMAGE (i=%u)\n",
                       names[i], names[j], (unsigned long long)delta, out);
                printf("  *** WARNING: Potential non-trivial identity might exist! ***\n");
                all_clear = 0;
            }
            else
            {
                printf("Delta = (%-11s << 32) | %-11s = 0x%016llx  NOT in image.\n",
                       names[i], names[j], (unsigned long long)delta);
            }
        }
    }

    printf("\n");
    if (all_clear)
    {
        printf("All 8 non-trivial Deltas are NOT in the image of H.\n");
        printf("Conclusion: No non-trivial arithmetic identity exists.\n");
    }
    else
    {
        printf("Some Delta(s) found in image – further analysis required.\n");
    }

    return 0;
}