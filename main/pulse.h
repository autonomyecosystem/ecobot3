#pragma once
#include <stdint.h>
#include <stdbool.h>

/* Event-driven servo/buzzer timing. No waits in tasks and no flash calls in ISR. */
typedef struct {
    uint32_t frame, pan, tilt, buzz, elapsed;
    bool buzz_high;
} pulse_t;
typedef struct { uint32_t set, clear, delay; } pulse_event_t;
#define PULSE_PAN (1U << 14)
#define PULSE_TILT (1U << 12)
#define PULSE_BUZZ (1U << 15)
static inline __attribute__((always_inline)) uint32_t pulse_sub(uint32_t a, uint32_t b) { return a > b ? a-b : 0; }
static inline __attribute__((always_inline)) pulse_event_t pulse_step(pulse_t *p, uint32_t pan, uint32_t tilt, uint32_t half) {
    pulse_event_t out = {0};
    p->frame = pulse_sub(p->frame, p->elapsed);
    uint32_t old_pan = p->pan, old_tilt = p->tilt;
    p->pan = pulse_sub(p->pan, p->elapsed);
    p->tilt = pulse_sub(p->tilt, p->elapsed);
    p->buzz = pulse_sub(p->buzz, p->elapsed);
    if (old_pan && !p->pan) out.clear |= PULSE_PAN;
    if (old_tilt && !p->tilt) out.clear |= PULSE_TILT;
    if (!p->frame) {
        p->frame = 20000; p->pan = pan; p->tilt = tilt;
        out.set |= PULSE_PAN | PULSE_TILT;
    }
    if (!half) { p->buzz_high = false; p->buzz = 0; out.clear |= PULSE_BUZZ; }
    else if (!p->buzz) {
        p->buzz_high = !p->buzz_high; p->buzz = half;
        if (p->buzz_high) out.set |= PULSE_BUZZ; else out.clear |= PULSE_BUZZ;
    }
    out.delay = p->frame;
    if (p->pan && p->pan < out.delay) out.delay = p->pan;
    if (p->tilt && p->tilt < out.delay) out.delay = p->tilt;
    if (p->buzz && p->buzz < out.delay) out.delay = p->buzz;
    if (out.delay < 10) out.delay = 10;
    p->elapsed = out.delay;
    return out;
}
