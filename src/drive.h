#pragma once
#include <math.h>
#include <stdbool.h>
#include <stdint.h>

#define DEF_PWM_MIN_MOVE 35
#define DEF_PWM_MAX 255
#define DEF_DEAD_ZONE 8
#define DEF_EXPO_CURVE 1.8f
#define DEF_TURN_MIX 0.85f
#define DEF_SPIN_BAND 0.0f
#define DEF_SLEW_RATE 1100
#define DEF_BRAKE_ZERO 8
#define STR_HEADROOM 0.15f
#define JOY_RADIUS 100.0f
#define PWM_FLOOR 0.001f

typedef struct {
    int pwm_l;
    int pwm_r;
    bool dir_l;
    bool dir_r;
} motor_out_t;

typedef struct {
    float current;
    bool dir;
    uint32_t brake_start_ms;
} slew_state_t;

typedef struct {
    int pwm_min_move;
    int dead_zone;
    float expo_curve;
    float turn_mix;
    float spin_band;
    int slew_rate;
    int brake_zero;
    bool invert_left;
    bool invert_right;
    bool invert_steering;
} drive_cfg_t;

static inline float ecobot_deadzone(const drive_cfg_t *cfg, float v) {
    float dz = (float)cfg->dead_zone;
    if (v > -dz && v < dz) return 0.0f;
    float s = (v > 0.0f) ? 1.0f : -1.0f;
    return s * (fabsf(v) - dz) / (JOY_RADIUS - dz);
}

static inline float ecobot_expo(const drive_cfg_t *cfg, float n) {
    if (n == 0.0f) return 0.0f;
    float s = (n > 0.0f) ? 1.0f : -1.0f;
    return s * powf(fabsf(n), cfg->expo_curve);
}

static inline int ecobot_scale_pwm(const drive_cfg_t *cfg, float n) {
    if (n <= 0.0f) return 0;
    if (n >= 1.0f) return DEF_PWM_MAX;
    return (int)((float)cfg->pwm_min_move + n * (float)(DEF_PWM_MAX - cfg->pwm_min_move));
}

static inline motor_out_t ecobot_arcade_mix(const drive_cfg_t *cfg, float thr, float str) {
    motor_out_t o = {0, 0, true, true};
    if (thr == 0.0f && str == 0.0f) return o;
    float abs_thr = fabsf(thr);
    if (abs_thr > cfg->spin_band) {
        float headroom = STR_HEADROOM + (1.0f - abs_thr) * (1.0f - STR_HEADROOM);
        float str_max = headroom / cfg->turn_mix;
        if (str > str_max) str = str_max;
        if (str < -str_max) str = -str_max;
    }
    float raw_l = thr + str * cfg->turn_mix;
    float raw_r = thr - str * cfg->turn_mix;
    float mx = fabsf(raw_l) > fabsf(raw_r) ? fabsf(raw_l) : fabsf(raw_r);
    if (mx > 1.0f) {
        raw_l /= mx;
        raw_r /= mx;
    }

    float l;
    float r;
    if (abs_thr <= cfg->spin_band) {
        float k = (cfg->spin_band > 0.001f) ? (1.0f - (abs_thr / cfg->spin_band)) : 1.0f;
        l = raw_l * (1.0f - k) + (str * cfg->turn_mix) * k;
        r = raw_r * (1.0f - k) + (-str * cfg->turn_mix) * k;
    } else if (thr > 0.0f) {
        l = raw_l < PWM_FLOOR ? PWM_FLOOR : raw_l;
        r = raw_r < PWM_FLOOR ? PWM_FLOOR : raw_r;
    } else {
        l = raw_l > -PWM_FLOOR ? -PWM_FLOOR : raw_l;
        r = raw_r > -PWM_FLOOR ? -PWM_FLOOR : raw_r;
    }

    o.dir_l = l >= 0.0f;
    o.dir_r = r >= 0.0f;
    o.pwm_l = ecobot_scale_pwm(cfg, fabsf(l));
    o.pwm_r = ecobot_scale_pwm(cfg, fabsf(r));
    return o;
}

static inline void ecobot_slew_motor(const drive_cfg_t *cfg, slew_state_t *s,
                                     float target_pwm, bool target_dir,
                                     uint32_t now_ms, uint32_t dt_ms) {
    float max_delta = ((float)cfg->slew_rate * (float)(dt_ms < 1 ? 1 : dt_ms)) / 1000.0f;
    if (target_dir != s->dir && s->current > 0.5f) {
        s->current -= max_delta;
        if (s->current < 0.0f) s->current = 0.0f;
        return;
    }
    if (target_dir != s->dir && s->current <= 0.5f) {
        if (s->brake_start_ms == 0) s->brake_start_ms = now_ms ? now_ms : 1;
        if ((now_ms - s->brake_start_ms) < (uint32_t)cfg->brake_zero) return;
        s->brake_start_ms = 0;
        s->dir = target_dir;
    }
    float diff = target_pwm - s->current;
    if (diff > max_delta) {
        s->current += max_delta;
    } else if (diff < -max_delta) {
        float fast_delta = max_delta * 4.0f;
        s->current = (diff < -fast_delta) ? (s->current - fast_delta) : target_pwm;
    } else {
        s->current = target_pwm;
    }
}
