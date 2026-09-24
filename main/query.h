#pragma once
#include <stddef.h>
#include <stdbool.h>
static inline int ecobot_hex(char c) {
    if (c >= '0' && c <= '9') return c-'0';
    if (c >= 'a' && c <= 'f') return c-'a'+10;
    if (c >= 'A' && c <= 'F') return c-'A'+10;
    return -1;
}
static inline bool ecobot_decode(const char *src, char *dst, size_t size) {
    size_t n = 0;
    if (!size) return false;
    while (*src) {
        unsigned char c = (unsigned char)*src++;
        if (c == '%') {
            if (!src[0] || !src[1]) return false;
            int hi = ecobot_hex(src[0]), lo = ecobot_hex(src[1]);
            if (hi < 0 || lo < 0 || !(c = (unsigned char)(hi*16+lo))) return false;
            src += 2;
        } else if (c == '+') c = ' ';
        if (n+1 >= size) return false;
        dst[n++] = (char)c;
    }
    dst[n] = 0;
    return true;
}
