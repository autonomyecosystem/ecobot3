#pragma once
#include <stddef.h>
#include <stdint.h>
#include <string.h>

/* Captive DNS: one uncompressed IN question; A resolves locally, other types have no answer. */
static inline size_t ecobot_dns_reply(uint8_t *buf, size_t length, size_t capacity) {
    if (length < 12 || length > capacity || (buf[2] & 0xf8) || buf[4] || buf[5] != 1) return 0;
    size_t p = 12;
    while (p < length && buf[p]) {
        uint8_t label = buf[p++];
        if (label > 63 || label > length - p || p + label > 266) return 0;
        p += label;
    }
    if (p >= length || length - p < 5) return 0;
    p++;
    unsigned type = ((unsigned)buf[p] << 8) | buf[p+1];
    if (buf[p+2] || buf[p+3] != 1) return 0;
    p += 4;
    if (type == 1 && capacity - p < 16) return 0;
    buf[2] = 0x80 | (buf[2] & 1); buf[3] = 0;
    memset(buf+6, 0, 6);
    if (type == 1) {
        const uint8_t answer[16] = {0xc0,0x0c,0,1,0,1,0,0,0,60,0,4,192,168,4,1};
        buf[7] = 1;
        memcpy(buf+p, answer, sizeof(answer));
        p += sizeof(answer);
    }
    return p;
}
