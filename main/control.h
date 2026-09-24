#pragma once
#include <stdbool.h>
#include <stdint.h>

/* Pure session logic shared with the host safety tests. Call under state_mutex. */
typedef struct {
    uint32_t cid, sid, seen_ms;
    uint16_t seq;
    bool active, has_seq;
} control_t;

static inline bool control_newer(uint16_t a, uint16_t b) {
    return (int16_t)(a - b) > 0;
}
static inline bool control_owner(const control_t *c, uint32_t cid, uint32_t sid) {
    return c->active && cid && sid && c->cid == cid && c->sid == sid;
}
static inline bool control_expired(const control_t *c, uint32_t now, uint32_t timeout) {
    return c->active && (uint32_t)(now - c->seen_ms) >= timeout;
}
static inline bool control_sequence(control_t *c, uint16_t seq) {
    if (!seq || (c->has_seq && !control_newer(seq, c->seq))) return false;
    c->seq = seq;
    c->has_seq = true;
    return true;
}
static inline void control_begin(control_t *c, uint32_t cid, uint32_t sid, uint32_t now) {
    *c = (control_t){.cid = cid, .sid = sid, .seen_ms = now, .active = true};
}
static inline void control_end(control_t *c) {
    *c = (control_t){0};
}
