#pragma once
#include <stdbool.h>
#include <stddef.h>
#include "app_config.h"

/* Pure HTTP API rules shared with the host tests. */

/* The name is the open AP SSID and is written into JSON without escaping. */
static inline bool ecobot_name_char_ok(char c) {
    return (c >= 'A' && c <= 'Z') || (c >= 'a' && c <= 'z') ||
           (c >= '0' && c <= '9') || c == ' ' || c == '-' || c == '_' || c == '.';
}
static inline bool ecobot_name_ok(const char *name) {
    size_t len = 0;
    for (; name[len]; len++)
        if (len >= ECOBOT_MAX_NAME_LEN || !ecobot_name_char_ok(name[len])) return false;
    return len > 0;
}

/* Media types are case-insensitive and may carry parameters (RFC 9110 §8.3). */
static inline bool ecobot_octet_stream(const char *type) {
    static const char want[] = "application/octet-stream";
    size_t i = 0;
    for (; want[i]; i++) {
        char c = type[i];
        if (c >= 'A' && c <= 'Z') c = (char)(c + 32);
        if (c != want[i]) return false;
    }
    while (type[i] == ' ' || type[i] == '\t') i++;
    return !type[i] || type[i] == ';';
}
