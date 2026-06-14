#include <math.h>
#include <stdbool.h>
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>

#include "freertos/FreeRTOS.h"
#include "freertos/task.h"
#include "driver/gpio.h"
#include "driver/pwm.h"
#include "esp_event_loop.h"
#include "esp_http_server.h"
#include "esp_ota_ops.h"
#include "esp_partition.h"
#include "esp_system.h"
#include "esp_wifi.h"
#include "nvs.h"
#include "nvs_flash.h"
#include "tcpip_adapter.h"
#include "lwip/sockets.h"

#include "app_config.h"
#include "drive.h"
#include "web_assets.h"

#if __has_include("rom/ets_sys.h")
#include "rom/ets_sys.h"
#endif

#define LOG_TAG "ECOBOT3"
#define AP_IP0 192
#define AP_IP1 168
#define AP_IP2 4
#define AP_IP3 1
#define MOTOR_PWM_PERIOD_US 1000U

#if CONFIG_ECOBOT_BOARD_MOTORSHIELD_L293D
#define BOARD_L293D 1
#elif CONFIG_ECOBOT_BOARD_D1MINI_DUAL_PWM
#define BOARD_D1MINI 1
#else
#define BOARD_MX1919 1
#endif

#if BOARD_L293D
static const int PWM_LEFT = 5, PWM_RIGHT = 4, DIR_LEFT = 0, DIR_RIGHT = 2;
static const uint32_t pwm_pins[] = {5, 4};
#elif BOARD_D1MINI
static const int PWM_LEFT = 5, DIR_LEFT = 4, PWM_RIGHT = 0, DIR_RIGHT = 2;
static const uint32_t pwm_pins[] = {5, 4, 0, 2};
#else
static const int MX_LEFT_INA = 5, MX_LEFT_INB = 4, MX_RIGHT_INA = 0, MX_RIGHT_INB = 2;
static const uint32_t pwm_pins[] = {5, 4, 0, 2};
#endif

static const int SERVO_PAN_PIN = 14;
static const int SERVO_TILT_PIN = 12;
static const int RELAY_CANNON = 13;
static const int BUZZER_SIREN = 15;

#if !CONFIG_ECOBOT_DEBUG_SERIAL
#define LIGHTS_FIREIR_ENABLED 1
static const int relay_pins[] = {13, -1, 1, 3};
static const int relay_count = 4;
#else
static const int relay_pins[] = {13, -1};
static const int relay_count = 2;
#endif

static httpd_handle_t web_server;
static nvs_handle_t nvs_cfg;

static drive_cfg_t drive_cfg = {
    .pwm_min_move = DEF_PWM_MIN_MOVE,
    .dead_zone = DEF_DEAD_ZONE,
    .expo_curve = DEF_EXPO_CURVE,
    .turn_mix = DEF_TURN_MIX,
    .spin_band = DEF_SPIN_BAND,
    .slew_rate = DEF_SLEW_RATE,
    .brake_zero = DEF_BRAKE_ZERO,
};
static int wifi_channel = DEF_WIFI_CHANNEL;

static char vehicle_name[ECOBOT_MAX_NAME_LEN + 1] = ECOBOT_DEFAULT_NAME;
static char default_vehicle_prefix[ECOBOT_MAX_NAME_LEN + 1];
static char ap_ssid[ECOBOT_MAX_NAME_LEN + 1];
static bool vehicle_name_auto = true;

static bool web_content_ok;
static bool relay_state[4];
static uint32_t relay_timer[4];
static bool siren_active, siren_silent;
static uint32_t siren_start_ms, siren_last_update_ms, buzzer_freq;
static uint8_t siren_mode;

static int pan_angle = 90, tilt_angle = 90;
static bool motors_running;
static int last_joy_x, last_joy_y;
static uint32_t last_js_cmd_ms, last_motor_apply_ms;
static uint16_t last_js_seq;
static bool last_js_seq_valid, emergency_stop_latched;
static slew_state_t slew_l = {0, true, 0}, slew_r = {0, true, 0};

static bool lock_active;
static uint32_t lock_last_seen_ms, lock_client_ip, lock_client_id;
static bool pending_ap_restart, pending_reboot, ota_enabled;
static uint32_t ap_restart_at_ms, reboot_at_ms, ota_enabled_at_ms;

static const char *const prefix_names[] = {
    "Topolino", "Minni", "Paperino", "Paperina", "Pippo", "Pluto", "Orazio", "Clarabella",
    "Paperone", "QuiQuoQua", "Archimede", "Gastone", "Amelia", "Rockerduck", "Gambadilegno", "MacchiaNera",
    "Cip", "Ciop", "Simba", "Nala", "Timon", "Pumbaa", "Mufasa", "Rafiki",
    "Stitch", "Lilo", "Moana", "Maui", "Elsa", "Anna", "Woody", "Buzz", "WallE", "Eve"
};

static uint32_t now_ms(void) {
    return (uint32_t)(xTaskGetTickCount() * portTICK_PERIOD_MS);
}

static void delay_us(uint32_t us) {
#if __has_include("rom/ets_sys.h")
    ets_delay_us(us);
#else
    vTaskDelay(pdMS_TO_TICKS((us / 1000U) + 1U));
#endif
}

static int clamp_int(int v, int lo, int hi) {
    return v < lo ? lo : (v > hi ? hi : v);
}

static float clamp_float(float v, float lo, float hi) {
    return v < lo ? lo : (v > hi ? hi : v);
}

static long map_long(long x, long in_min, long in_max, long out_min, long out_max) {
    return (x - in_min) * (out_max - out_min) / (in_max - in_min) + out_min;
}

static size_t copy_str(char *dst, const char *src, size_t size) {
    size_t len = strlen(src);
    if (size) {
        size_t n = len >= size ? size - 1 : len;
        memcpy(dst, src, n);
        dst[n] = 0;
    }
    return len;
}

static size_t cat_str(char *dst, const char *src, size_t size) {
    size_t d = strnlen(dst, size);
    if (d == size) return d + strlen(src);
    return d + copy_str(dst + d, src, size - d);
}

static void gpio_out(int pin) {
    if (pin < 0) return;
    gpio_config_t cfg = {0};
    cfg.pin_bit_mask = 1ULL << pin;
    cfg.mode = GPIO_MODE_OUTPUT;
    gpio_config(&cfg);
}

static uint32_t crc32_calc(const uint8_t *data, size_t len) {
    uint32_t crc = 0xffffffffUL;
    for (size_t i = 0; i < len; i++) {
        crc ^= data[i];
        for (int k = 0; k < 8; k++) crc = (crc >> 1) ^ (0xedb88320UL & (-(int32_t)(crc & 1)));
    }
    return ~crc;
}

static void verify_web_content(void) {
    bool html_ok = crc32_calc(html_page, html_page_SIZE) == html_page_CRC;
    bool js_ok = crc32_calc(vjoystick_js, vjoystick_js_SIZE) == vjoystick_js_CRC;
    web_content_ok = html_ok && js_ok;
    printf("[%s] web content html=%s js=%s\n", LOG_TAG, html_ok ? "OK" : "FAIL", js_ok ? "OK" : "FAIL");
}

static int pwm_channel_for_pin(int pin) {
    for (int i = 0; i < (int)(sizeof(pwm_pins) / sizeof(pwm_pins[0])); i++) {
        if ((int)pwm_pins[i] == pin) return i;
    }
    return -1;
}

static void pwm_pin_write(int pin, int pwm) {
    int ch = pwm_channel_for_pin(pin);
    pwm = clamp_int(pwm, 0, 255);
    if (ch >= 0) {
        uint32_t duty = ((uint32_t)pwm * MOTOR_PWM_PERIOD_US) / 255U;
        pwm_set_duty(ch, duty);
        pwm_start();
    } else if (pin >= 0) {
        gpio_set_level((gpio_num_t)pin, pwm > 0);
    }
}

static void motor_pwm_init(void) {
    uint32_t duties[sizeof(pwm_pins) / sizeof(pwm_pins[0])] = {0};
    pwm_init(MOTOR_PWM_PERIOD_US, duties, sizeof(pwm_pins) / sizeof(pwm_pins[0]), pwm_pins);
    pwm_start();
}

static void apply_motors(motor_out_t m) {
    if (drive_cfg.invert_left) m.dir_l = !m.dir_l;
    if (drive_cfg.invert_right) m.dir_r = !m.dir_r;
#if BOARD_L293D
    pwm_pin_write(PWM_LEFT, m.pwm_l);
    pwm_pin_write(PWM_RIGHT, m.pwm_r);
    gpio_set_level((gpio_num_t)DIR_LEFT, m.dir_l ? 1 : 0);
    gpio_set_level((gpio_num_t)DIR_RIGHT, m.dir_r ? 0 : 1);
#elif BOARD_D1MINI
    if (m.dir_l) { pwm_pin_write(PWM_LEFT, m.pwm_l); pwm_pin_write(DIR_LEFT, 0); }
    else { pwm_pin_write(DIR_LEFT, m.pwm_l); pwm_pin_write(PWM_LEFT, 0); }
    if (m.dir_r) { pwm_pin_write(DIR_RIGHT, m.pwm_r); pwm_pin_write(PWM_RIGHT, 0); }
    else { pwm_pin_write(PWM_RIGHT, m.pwm_r); pwm_pin_write(DIR_RIGHT, 0); }
#else
    if (m.pwm_l <= 0) { pwm_pin_write(MX_LEFT_INA, 0); pwm_pin_write(MX_LEFT_INB, 0); }
    else if (m.dir_l) { pwm_pin_write(MX_LEFT_INA, m.pwm_l); pwm_pin_write(MX_LEFT_INB, 0); }
    else { pwm_pin_write(MX_LEFT_INA, 0); pwm_pin_write(MX_LEFT_INB, m.pwm_l); }
    if (m.pwm_r <= 0) { pwm_pin_write(MX_RIGHT_INA, 0); pwm_pin_write(MX_RIGHT_INB, 0); }
    else if (m.dir_r) { pwm_pin_write(MX_RIGHT_INA, m.pwm_r); pwm_pin_write(MX_RIGHT_INB, 0); }
    else { pwm_pin_write(MX_RIGHT_INA, 0); pwm_pin_write(MX_RIGHT_INB, m.pwm_r); }
#endif
}

static void slew_reset(void) {
    slew_l = (slew_state_t){0, true, 0};
    slew_r = (slew_state_t){0, true, 0};
}

static void stop_motors(void) {
    motor_out_t z = {0, 0, true, true};
    apply_motors(z);
    slew_reset();
}

static void drive_from_joystick(int raw_x, int raw_y) {
    if (drive_cfg.invert_steering) raw_x = -raw_x;
    float thr = ecobot_expo(&drive_cfg, ecobot_deadzone(&drive_cfg, (float)raw_y));
    float str = ecobot_expo(&drive_cfg, ecobot_deadzone(&drive_cfg, (float)raw_x));
    if (thr == 0.0f && str == 0.0f) {
        stop_motors();
        return;
    }
    motor_out_t target = ecobot_arcade_mix(&drive_cfg, thr, str);
    static uint32_t last_call_ms;
    uint32_t n = now_ms();
    uint32_t dt = last_call_ms ? n - last_call_ms : 1;
    if (dt > 50) dt = 50;
    last_call_ms = n;
    ecobot_slew_motor(&drive_cfg, &slew_l, target.pwm_l, target.dir_l, n, dt);
    ecobot_slew_motor(&drive_cfg, &slew_r, target.pwm_r, target.dir_r, n, dt);
    apply_motors((motor_out_t){(int)slew_l.current, (int)slew_r.current, slew_l.dir, slew_r.dir});
}

static bool seq_newer(uint16_t seq, uint16_t last) {
    return (int16_t)(seq - last) > 0;
}

static void build_default_prefix(const uint8_t mac[6]) {
    uint32_t h = 2166136261UL;
    for (int i = 0; i < 6; i++) {
        h ^= mac[i];
        h *= 16777619UL;
    }
    copy_str(default_vehicle_prefix, prefix_names[h % (sizeof(prefix_names) / sizeof(prefix_names[0]))], sizeof(default_vehicle_prefix));
}

static void build_auto_ssid(const uint8_t mac[6]) {
    char suffix[8];
    snprintf(suffix, sizeof(suffix), "-%02X%02X%02X", mac[3], mac[4], mac[5]);
    copy_str(ap_ssid, default_vehicle_prefix, sizeof(ap_ssid) - 7);
    cat_str(ap_ssid, suffix, sizeof(ap_ssid));
}

typedef struct __attribute__((packed)) {
    int16_t pwm_min, dead_zone, slew_rate, brake_zero, wifi_ch;
    float expo, turn_mix, spin_band;
    uint16_t flags;
} drive_blob_t;

static void storage_load(void) {
    size_t len = sizeof(vehicle_name);
    if (nvs_get_str(nvs_cfg, "name", vehicle_name, &len) == ESP_OK && vehicle_name[0]) {
        vehicle_name_auto = strcmp(vehicle_name, ECOBOT_DEFAULT_NAME) == 0;
    }
    drive_blob_t b;
    len = sizeof(b);
    if (nvs_get_blob(nvs_cfg, "drive", &b, &len) == ESP_OK && len == sizeof(b)) {
        drive_cfg.pwm_min_move = clamp_int(b.pwm_min, 0, 200);
        drive_cfg.dead_zone = clamp_int(b.dead_zone, 0, 50);
        drive_cfg.expo_curve = clamp_float(b.expo, 0.5f, 3.0f);
        drive_cfg.turn_mix = clamp_float(b.turn_mix, 0.1f, 1.0f);
        drive_cfg.spin_band = clamp_float(b.spin_band, 0.0f, 0.5f);
        drive_cfg.slew_rate = clamp_int(b.slew_rate <= 500 ? b.slew_rate * 10 : b.slew_rate, 600, 3000);
        drive_cfg.brake_zero = clamp_int(b.brake_zero, 0, 50);
        wifi_channel = clamp_int(b.wifi_ch, 1, 13);
        drive_cfg.invert_left = (b.flags & 1) != 0;
        drive_cfg.invert_right = (b.flags & 2) != 0;
        drive_cfg.invert_steering = (b.flags & 4) != 0;
    }
}

static void storage_save_name(void) {
    nvs_set_str(nvs_cfg, "name", vehicle_name);
    nvs_commit(nvs_cfg);
}

static void storage_save_drive(void) {
    drive_blob_t b = {
        .pwm_min = drive_cfg.pwm_min_move,
        .dead_zone = drive_cfg.dead_zone,
        .slew_rate = drive_cfg.slew_rate,
        .brake_zero = drive_cfg.brake_zero,
        .wifi_ch = wifi_channel,
        .expo = drive_cfg.expo_curve,
        .turn_mix = drive_cfg.turn_mix,
        .spin_band = drive_cfg.spin_band,
        .flags = (drive_cfg.invert_left ? 1 : 0) | (drive_cfg.invert_right ? 2 : 0) | (drive_cfg.invert_steering ? 4 : 0),
    };
    nvs_set_blob(nvs_cfg, "drive", &b, sizeof(b));
    nvs_commit(nvs_cfg);
}

static void http_send(httpd_req_t *req, int status, const char *type, const char *body) {
    char st[32];
    const char *reason = "OK";
    if (status == 204) reason = "No Content";
    else if (status == 302) reason = "Found";
    else if (status == 400) reason = "Bad Request";
    else if (status == 403) reason = "Forbidden";
    else if (status == 404) reason = "Not Found";
    else if (status == 423) reason = "Locked";
    else if (status == 500) reason = "Internal Server Error";
    else if (status == 503) reason = "Service Unavailable";
    snprintf(st, sizeof(st), "%d %s", status, reason);
    httpd_resp_set_status(req, st);
    httpd_resp_set_type(req, type ? type : "text/plain");
    httpd_resp_set_hdr(req, "Connection", "close");
    httpd_resp_send(req, body ? body : "", body ? HTTPD_RESP_USE_STRLEN : 0);
}

static void no_cache(httpd_req_t *req) {
    httpd_resp_set_hdr(req, "Cache-Control", "no-cache, no-store, must-revalidate");
    httpd_resp_set_hdr(req, "Pragma", "no-cache");
}

static int qstr(httpd_req_t *req, const char *key, char *out, size_t out_len) {
    size_t len = httpd_req_get_url_query_len(req) + 1;
    if (len <= 1) return 0;
    char *buf = malloc(len);
    if (!buf) return 0;
    int ok = 0;
    if (httpd_req_get_url_query_str(req, buf, len) == ESP_OK &&
        httpd_query_key_value(buf, key, out, out_len) == ESP_OK) ok = 1;
    free(buf);
    return ok;
}

static int qint(httpd_req_t *req, const char *key, int def, bool *present) {
    char b[32];
    if (!qstr(req, key, b, sizeof(b))) {
        if (present) *present = false;
        return def;
    }
    if (present) *present = true;
    return atoi(b);
}

static float qfloat(httpd_req_t *req, const char *key, float def, bool *present) {
    char b[32];
    if (!qstr(req, key, b, sizeof(b))) {
        if (present) *present = false;
        return def;
    }
    if (present) *present = true;
    return strtof(b, NULL);
}

static uint32_t req_ip(httpd_req_t *req) {
    int fd = httpd_req_to_sockfd(req);
    struct sockaddr_in peer;
    socklen_t len = sizeof(peer);
    if (fd >= 0 && getpeername(fd, (struct sockaddr *)&peer, &len) == 0) return peer.sin_addr.s_addr;
    return 0;
}

static uint32_t req_cid(httpd_req_t *req) {
    char s[16];
    if (!qstr(req, "cid", s, sizeof(s))) return 0;
    return (uint32_t)strtoul(s, NULL, 16);
}

static int sta_count(void) {
    wifi_sta_list_t list;
    return esp_wifi_ap_get_sta_list(&list) == ESP_OK ? list.num : 0;
}

static void check_lock_decay(void) {
    if (lock_active && now_ms() - lock_last_seen_ms > LOCK_TIMEOUT_MS) {
        lock_active = false;
        lock_client_ip = lock_client_id = 0;
    }
}

static bool lock_match(uint32_t ip, uint32_t cid) {
    return ip == lock_client_ip || (cid && lock_client_id && cid == lock_client_id);
}

static bool verify_lock(httpd_req_t *req) {
    check_lock_decay();
    if (!lock_active) return true;
    uint32_t ip = req_ip(req), cid = req_cid(req);
    if (lock_match(ip, cid) || sta_count() <= 1) {
        lock_client_ip = ip;
        if (cid) lock_client_id = cid;
        lock_last_seen_ms = now_ms();
        return true;
    }
    http_send(req, 423, "text/plain", "LOCKED");
    return false;
}

static bool control_session_active(void) {
    return motors_running ||
           (lock_active && now_ms() - lock_last_seen_ms <= LOCK_TIMEOUT_MS) ||
           (last_js_cmd_ms && now_ms() - last_js_cmd_ms <= 30000U);
}

static void redirect_launch(httpd_req_t *req) {
    httpd_resp_set_status(req, "302 Found");
    httpd_resp_set_hdr(req, "Location", "http://192.168.4.1/launch");
    no_cache(req);
    httpd_resp_send(req, "", 0);
}

static esp_err_t h_html(httpd_req_t *req) {
    if (!web_content_ok) {
        http_send(req, 503, "text/plain", "Web content CRC error - reflash.");
        return ESP_OK;
    }
    no_cache(req);
    httpd_resp_set_hdr(req, "X-Vehicle-Name", vehicle_name);
    httpd_resp_set_hdr(req, "Content-Encoding", "gzip");
    httpd_resp_set_hdr(req, "Vary", "Accept-Encoding");
    httpd_resp_set_type(req, "text/html; charset=utf-8");
    for (size_t p = 0; p < html_page_SIZE; p += 4096) {
        size_t n = html_page_SIZE - p;
        if (n > 4096) n = 4096;
        if (httpd_resp_send_chunk(req, (const char *)html_page + p, n) != ESP_OK) return ESP_OK;
        vTaskDelay(1);
    }
    httpd_resp_send_chunk(req, NULL, 0);
    return ESP_OK;
}

static esp_err_t h_vjoy(httpd_req_t *req) {
    httpd_resp_set_hdr(req, "Cache-Control", "public, max-age=3600");
    httpd_resp_set_hdr(req, "Content-Encoding", "gzip");
    httpd_resp_set_hdr(req, "Vary", "Accept-Encoding");
    httpd_resp_set_type(req, "application/javascript");
    httpd_resp_send(req, (const char *)vjoystick_js, vjoystick_js_SIZE);
    return ESP_OK;
}

static void ack(char *out, size_t len, const char *state, uint16_t seq, int x, int y) {
    snprintf(out, len, "%s;seq=%u;x=%d;y=%d;ms=%lu;estop=%d",
             state, seq, x, y, (unsigned long)now_ms(), emergency_stop_latched ? 1 : 0);
}

static esp_err_t h_jsdata(httpd_req_t *req) {
    no_cache(req);
    if (!verify_lock(req)) return ESP_OK;
    int x = qint(req, "x", 0, NULL), y = qint(req, "y", 0, NULL);
    bool stop = x == 0 && y == 0;
    char response[96];
    if (emergency_stop_latched && !stop) {
        ack(response, sizeof(response), "ESTOP", 0, 0, 0);
        http_send(req, 423, "text/plain", response);
        return ESP_OK;
    }
    if (stop) {
        last_js_seq = 0;
        last_js_seq_valid = false;
    }
    bool has_seq;
    int raw_seq = qint(req, "seq", 0, &has_seq);
    uint16_t seq = 0;
    if (!stop && has_seq) {
        if (raw_seq <= 0 || raw_seq > 65535) {
            ack(response, sizeof(response), "OLD", 0, x, y);
            http_send(req, 200, "text/plain", response);
            return ESP_OK;
        }
        seq = (uint16_t)raw_seq;
        if (last_js_seq_valid && !seq_newer(seq, last_js_seq)) {
            ack(response, sizeof(response), "OLD", seq, x, y);
            http_send(req, 200, "text/plain", response);
            return ESP_OK;
        }
        last_js_seq = seq;
        last_js_seq_valid = true;
    }
    drive_from_joystick(x, y);
    last_joy_x = x;
    last_joy_y = y;
    last_js_cmd_ms = now_ms();
    motors_running = abs(x) > drive_cfg.dead_zone || abs(y) > drive_cfg.dead_zone;
    ack(response, sizeof(response), stop ? "STOP" : "ACK", seq, x, y);
    http_send(req, 200, "text/plain", response);
    return ESP_OK;
}

static esp_err_t h_servo(httpd_req_t *req) {
    no_cache(req);
    if (!verify_lock(req)) return ESP_OK;
    bool p;
    int v = qint(req, "pan", pan_angle, &p);
    if (p) pan_angle = clamp_int(v, 0, 180);
    v = qint(req, "tilt", tilt_angle, &p);
    if (p) tilt_angle = clamp_int(v, 0, 180);
    http_send(req, 200, "text/plain", "OK");
    return ESP_OK;
}

static void relay_set(int idx, bool on) {
    if (idx < 0 || idx >= relay_count || idx == 1) return;
    relay_state[idx] = on;
    gpio_set_level((gpio_num_t)relay_pins[idx], on ? 1 : 0);
}

static void siren_start(void) {
    if (siren_active) return;
    siren_mode = esp_random() % 3;
    siren_start_ms = siren_last_update_ms = now_ms();
    siren_active = true;
    siren_silent = false;
    relay_state[1] = true;
}

static esp_err_t h_action(httpd_req_t *req) {
    no_cache(req);
    if (!verify_lock(req)) return ESP_OK;
    bool present;
    int t = qint(req, "type", 0, &present);
    if (!present) {
        http_send(req, 400, "text/plain", "No type");
        return ESP_OK;
    }
#ifndef LIGHTS_FIREIR_ENABLED
    if (t == 3 || t == 4) {
        http_send(req, 503, "text/plain", "LIGHTS/FIRE_IR non disponibili: DEBUG_SERIAL attivo");
        return ESP_OK;
    }
#endif
    int idx = t - 1;
    if (idx < 0 || idx >= relay_count) {
        http_send(req, 404, "text/plain", "Action undefined");
        return ESP_OK;
    }
    if (t == 1) {
        relay_set(0, true);
        relay_timer[0] = now_ms();
        if (relay_timer[0] == 0) relay_timer[0] = 1;
        http_send(req, 200, "text/plain", "CANNON:FIRED");
    } else if (t == 2) {
        siren_start();
        http_send(req, 200, "text/plain", "SIREN:FIRED");
    } else if (t == 3) {
        relay_set(idx, !relay_state[idx]);
        http_send(req, 200, "text/plain", relay_state[idx] ? "LIGHTS:ON" : "LIGHTS:OFF");
    } else if (t == 4) {
        relay_set(3, true);
        relay_timer[3] = now_ms();
        if (relay_timer[3] == 0) relay_timer[3] = 1;
        relay_state[3] = true;
        http_send(req, 200, "text/plain", "FIRE_IR:FIRED");
    }
    return ESP_OK;
}

static esp_err_t h_move(httpd_req_t *req) {
    no_cache(req);
    if (!verify_lock(req)) return ESP_OK;
    char d[8];
    if (!qstr(req, "dir", d, sizeof(d))) {
        http_send(req, 404, "text/plain", "Move: undefined");
        return ESP_OK;
    }
    if (!strcmp(d, "F")) { drive_from_joystick(0, (int)JOY_RADIUS); http_send(req, 200, "text/plain", "FWD"); }
    else if (!strcmp(d, "B")) { drive_from_joystick(0, -(int)JOY_RADIUS); http_send(req, 200, "text/plain", "BWD"); }
    else if (!strcmp(d, "L")) { drive_from_joystick(-(int)JOY_RADIUS, 0); http_send(req, 200, "text/plain", "LFT"); }
    else if (!strcmp(d, "R")) { drive_from_joystick((int)JOY_RADIUS, 0); http_send(req, 200, "text/plain", "RGT"); }
    else if (!strcmp(d, "S")) { stop_motors(); http_send(req, 200, "text/plain", "STP"); }
    else { http_send(req, 404, "text/plain", "Move: undefined"); return ESP_OK; }
    if (!strcmp(d, "S")) { last_joy_x = last_joy_y = 0; motors_running = false; }
    else { last_js_cmd_ms = now_ms(); motors_running = true; }
    return ESP_OK;
}

static esp_err_t h_movedir(httpd_req_t *req) {
    no_cache(req);
    if (!verify_lock(req)) return ESP_OK;
    const char *dirs[] = {"F", "B", "L", "R", "S"};
    char val_s[32];
    const char *d = NULL;
    for (int i = 0; i < 5; i++) if (qstr(req, dirs[i], val_s, sizeof(val_s))) { d = dirs[i]; break; }
    if (!d) { http_send(req, 400, "text/plain", "No dir"); return ESP_OK; }
    if (!strcmp(d, "S")) {
        stop_motors(); last_joy_x = last_joy_y = 0; motors_running = false;
        http_send(req, 200, "text/plain", "OK"); return ESP_OK;
    }
    int val = atoi(val_s), joy_x = 0, joy_y = 0, jr = (int)JOY_RADIUS;
    if (!strcmp(d, "F")) joy_y = clamp_int(map_long(abs(val), 4000, 16000, 0, jr), 0, jr);
    else if (!strcmp(d, "B")) joy_y = -clamp_int(map_long(abs(val), 4000, 16000, 0, jr), 0, jr);
    else if (!strcmp(d, "R")) joy_x = clamp_int(map_long(abs(val), 2000, 10000, 0, jr), 0, jr);
    else if (!strcmp(d, "L")) joy_x = -clamp_int(map_long(abs(val), 2000, 10000, 0, jr), 0, jr);
    drive_from_joystick(joy_x, joy_y);
    last_joy_x = joy_x; last_joy_y = joy_y; last_js_cmd_ms = now_ms();
    motors_running = abs(joy_x) > drive_cfg.dead_zone || abs(joy_y) > drive_cfg.dead_zone;
    http_send(req, 200, "text/plain", "OK");
    return ESP_OK;
}

static bool ssid_char_ok(char c) {
    return (c >= 'A' && c <= 'Z') || (c >= 'a' && c <= 'z') ||
           (c >= '0' && c <= '9') || c == ' ' || c == '-' || c == '_' || c == '.';
}

static esp_err_t h_rename(httpd_req_t *req) {
    no_cache(req);
    char n[ECOBOT_MAX_NAME_LEN + 1];
    if (!qstr(req, "name", n, sizeof(n)) || !n[0]) {
        http_send(req, 400, "text/plain", "ERR: name mancante");
        return ESP_OK;
    }
    for (int i = 0; n[i]; i++) if (!ssid_char_ok(n[i])) {
        http_send(req, 400, "text/plain", "ERR: carattere non valido nel nome");
        return ESP_OK;
    }
    copy_str(vehicle_name, n, sizeof(vehicle_name));
    vehicle_name_auto = false;
    storage_save_name();
    copy_str(ap_ssid, vehicle_name, sizeof(ap_ssid));
    char r[48];
    snprintf(r, sizeof(r), "OK:%s", vehicle_name);
    http_send(req, 200, "text/plain", r);
    pending_ap_restart = true;
    ap_restart_at_ms = now_ms();
    return ESP_OK;
}

static esp_err_t h_reboot(httpd_req_t *req) {
    no_cache(req);
    stop_motors();
    motors_running = false;
    buzzer_freq = 0;
    siren_active = false;
    for (int i = 0; i < relay_count; i++) if (i != 1) relay_set(i, false);
    http_send(req, 200, "text/plain", "REBOOTING...");
    pending_reboot = true;
    reboot_at_ms = now_ms();
    return ESP_OK;
}

static esp_err_t h_getname(httpd_req_t *req) {
    char j[96];
    snprintf(j, sizeof(j), "{\"name\":\"%s\"}", vehicle_name);
    http_send(req, 200, "application/json", j);
    return ESP_OK;
}

static esp_err_t h_getservo(httpd_req_t *req) {
    char j[48];
    snprintf(j, sizeof(j), "{\"pan\":%d,\"tilt\":%d}", pan_angle, tilt_angle);
    http_send(req, 200, "application/json", j);
    return ESP_OK;
}

static esp_err_t h_getstates(httpd_req_t *req) {
    char j[96];
    int n = snprintf(j, sizeof(j), "{");
    for (int i = 0; i < relay_count; i++) {
        n += snprintf(j + n, sizeof(j) - n, "\"f%d\":%s%s", i + 1,
                      relay_state[i] ? "true" : "false", i < relay_count - 1 ? "," : "");
    }
    snprintf(j + n, sizeof(j) - n, "}");
    http_send(req, 200, "application/json", j);
    return ESP_OK;
}

static esp_err_t h_getdrive(httpd_req_t *req) {
    char j[256];
    snprintf(j, sizeof(j),
             "{\"pwmMin\":%d,\"deadZone\":%d,\"expo\":%.2f,\"turnMix\":%.2f,\"spinBand\":%.2f,"
             "\"slewRate\":%d,\"brakeZero\":%d,\"wifiChannel\":%d,\"invertLeft\":%s,"
             "\"invertRight\":%s,\"invertSteering\":%s}",
             drive_cfg.pwm_min_move, drive_cfg.dead_zone, drive_cfg.expo_curve, drive_cfg.turn_mix,
             drive_cfg.spin_band, drive_cfg.slew_rate, drive_cfg.brake_zero, wifi_channel,
             drive_cfg.invert_left ? "true" : "false", drive_cfg.invert_right ? "true" : "false",
             drive_cfg.invert_steering ? "true" : "false");
    http_send(req, 200, "application/json", j);
    return ESP_OK;
}

static esp_err_t h_savedrive(httpd_req_t *req) {
    no_cache(req);
    bool p;
    int old_channel = wifi_channel;
    bool old_inv_l = drive_cfg.invert_left, old_inv_r = drive_cfg.invert_right, old_inv_s = drive_cfg.invert_steering;
    drive_cfg.pwm_min_move = clamp_int(qint(req, "pwmMin", drive_cfg.pwm_min_move, &p), 0, 200);
    drive_cfg.dead_zone = clamp_int(qint(req, "deadZone", drive_cfg.dead_zone, &p), 0, 50);
    drive_cfg.expo_curve = clamp_float(qfloat(req, "expo", drive_cfg.expo_curve, &p), 0.5f, 3.0f);
    drive_cfg.turn_mix = clamp_float(qfloat(req, "turnMix", drive_cfg.turn_mix, &p), 0.1f, 1.0f);
    drive_cfg.spin_band = clamp_float(qfloat(req, "spinBand", drive_cfg.spin_band, &p), 0.0f, 0.5f);
    drive_cfg.slew_rate = clamp_int(qint(req, "slewRate", drive_cfg.slew_rate, &p), 600, 3000);
    drive_cfg.brake_zero = clamp_int(qint(req, "brakeZero", drive_cfg.brake_zero, &p), 0, 50);
    wifi_channel = clamp_int(qint(req, "wifiChannel", wifi_channel, &p), 1, 13);
    drive_cfg.invert_left = qint(req, "invertLeft", drive_cfg.invert_left, &p) != 0;
    drive_cfg.invert_right = qint(req, "invertRight", drive_cfg.invert_right, &p) != 0;
    drive_cfg.invert_steering = qint(req, "invertSteering", drive_cfg.invert_steering, &p) != 0;
    if (drive_cfg.invert_left != old_inv_l || drive_cfg.invert_right != old_inv_r || drive_cfg.invert_steering != old_inv_s) {
        stop_motors();
        motors_running = false;
    }
    storage_save_drive();
    if (wifi_channel != old_channel) {
        http_send(req, 200, "text/plain", "OK:CH_CHANGED");
        pending_ap_restart = true;
        ap_restart_at_ms = now_ms();
    } else {
        http_send(req, 200, "text/plain", "OK");
    }
    return ESP_OK;
}

static esp_err_t h_lock(httpd_req_t *req) {
    check_lock_decay();
    uint32_t ip = req_ip(req), cid = req_cid(req);
    if (!lock_active) {
        lock_active = true; lock_client_ip = ip; lock_client_id = cid; lock_last_seen_ms = now_ms();
        http_send(req, 200, "text/plain", "OK");
    } else if (lock_match(ip, cid) || sta_count() <= 1) {
        lock_client_ip = ip; if (cid) lock_client_id = cid; lock_last_seen_ms = now_ms();
        http_send(req, 200, "text/plain", "OK");
    } else {
        http_send(req, 423, "text/plain", "LOCKED");
    }
    return ESP_OK;
}

static esp_err_t h_stop(httpd_req_t *req) {
    stop_motors(); last_joy_x = last_joy_y = 0; motors_running = false;
    http_send(req, 200, "text/plain", "Stop");
    return ESP_OK;
}

static esp_err_t h_launch(httpd_req_t *req) {
    no_cache(req);
    const char *page =
        "<!DOCTYPE html><html><head><meta charset='utf-8'><meta name='viewport' content='width=device-width,initial-scale=1'>"
        "<title>ECOBOT-3</title><style>html,body{height:100%;margin:0;background:#060a0f;color:#00ff88;font-family:monospace;"
        "display:flex;align-items:center;justify-content:center;flex-direction:column;gap:16px}.btn{padding:16px 36px;border:2px solid #00ff88;"
        "color:#00ff88;text-decoration:none;background:#0a2018}</style></head><body><h1>ECOBOT-3</h1>"
        "<a class='btn' href='intent://192.168.4.1/#Intent;scheme=http;package=com.android.chrome;"
        "S.browser_fallback_url=http%3A%2F%2F192.168.4.1%2F;end'>Apri nella WebUI</a>"
        "<p>Oppure apri http://192.168.4.1/ nel browser.</p></body></html>";
    http_send(req, 200, "text/html; charset=utf-8", page);
    return ESP_OK;
}

static esp_err_t h_captive_android(httpd_req_t *req) {
    if (control_session_active()) http_send(req, 204, "text/plain", "");
    else redirect_launch(req);
    return ESP_OK;
}

static esp_err_t h_captive_success(httpd_req_t *req) {
    if (control_session_active()) http_send(req, 200, "text/plain", "Success");
    else redirect_launch(req);
    return ESP_OK;
}

static esp_err_t h_ota_get(httpd_req_t *req) {
    ota_enabled = true;
    ota_enabled_at_ms = now_ms();
    http_send(req, 200, "text/html",
              "<form method='POST' action='/update' enctype='application/octet-stream'>"
              "<input type='file' name='firmware'><button>UPLOAD</button></form>");
    return ESP_OK;
}

static esp_err_t h_ota_post(httpd_req_t *req) {
    if (!ota_enabled || now_ms() - ota_enabled_at_ms > OTA_ACTIVE_MS) {
        http_send(req, 403, "text/plain", "OTA disabled. Visit /otaon first.");
        return ESP_OK;
    }
    const esp_partition_t *part = esp_ota_get_next_update_partition(NULL);
    esp_ota_handle_t ota;
    if (!part || esp_ota_begin(part, OTA_SIZE_UNKNOWN, &ota) != ESP_OK) {
        http_send(req, 500, "text/plain", "OTA begin failed");
        return ESP_OK;
    }
    char buf[1024];
    int remaining = req->content_len;
    while (remaining > 0) {
        int r = httpd_req_recv(req, buf, remaining > (int)sizeof(buf) ? sizeof(buf) : remaining);
        if (r <= 0 || esp_ota_write(ota, buf, r) != ESP_OK) {
            esp_ota_abort(ota);
            http_send(req, 500, "text/plain", "OTA write failed");
            return ESP_OK;
        }
        remaining -= r;
    }
    if (esp_ota_end(ota) != ESP_OK || esp_ota_set_boot_partition(part) != ESP_OK) {
        http_send(req, 500, "text/plain", "OTA finalize failed");
        return ESP_OK;
    }
    http_send(req, 200, "text/plain", "OK: rebooting");
    pending_reboot = true;
    reboot_at_ms = now_ms();
    return ESP_OK;
}

static esp_err_t h_notfound(httpd_req_t *req) {
    if (control_session_active()) http_send(req, 204, "text/plain", "");
    else redirect_launch(req);
    return ESP_OK;
}

static void route(const char *uri, httpd_method_t method, esp_err_t (*handler)(httpd_req_t *)) {
    httpd_uri_t r = {.uri = uri, .method = method, .handler = handler, .user_ctx = NULL};
    httpd_register_uri_handler(web_server, &r);
}

static void http_start(void) {
    httpd_config_t cfg = HTTPD_DEFAULT_CONFIG();
    cfg.server_port = ECOBOT_HTTP_PORT;
    cfg.max_uri_handlers = 32;
    cfg.uri_match_fn = httpd_uri_match_wildcard;
    httpd_start(&web_server, &cfg);
    route("/", HTTP_GET, h_html);
    route("/joystick.html", HTTP_GET, h_html);
    route("/virtualjoystick.js", HTTP_GET, h_vjoy);
    route("/jsData.html", HTTP_GET, h_jsdata);
    route("/servo", HTTP_GET, h_servo);
    route("/action", HTTP_GET, h_action);
    route("/move", HTTP_GET, h_move);
    route("/movedir", HTTP_GET, h_movedir);
    route("/rename", HTTP_GET, h_rename);
    route("/reboot", HTTP_GET, h_reboot);
    route("/getname", HTTP_GET, h_getname);
    route("/getservo", HTTP_GET, h_getservo);
    route("/lock", HTTP_GET, h_lock);
    route("/getstates", HTTP_GET, h_getstates);
    route("/getdrive", HTTP_GET, h_getdrive);
    route("/savedrive", HTTP_GET, h_savedrive);
    route("/S", HTTP_GET, h_stop);
    route("/launch", HTTP_GET, h_launch);
    route("/otaon", HTTP_GET, h_ota_get);
    route("/update", HTTP_GET, h_ota_get);
    route("/update", HTTP_POST, h_ota_post);
    route("/generate_204", HTTP_GET, h_captive_android);
    route("/gen_204", HTTP_GET, h_captive_android);
    route("/hotspot-detect.html", HTTP_GET, h_captive_success);
    route("/library/test/success.html", HTTP_GET, h_captive_success);
    route("/connecttest.txt", HTTP_GET, h_captive_success);
    route("/ncsi.txt", HTTP_GET, h_captive_success);
    route("/favicon.ico", HTTP_GET, h_captive_android);
    route("/*", HTTP_GET, h_notfound);
}

static esp_err_t wifi_event(void *ctx, system_event_t *event) {
    (void)ctx; (void)event;
    return ESP_OK;
}

static void wifi_init_with_ssid(void) {
    wifi_init_config_t init = WIFI_INIT_CONFIG_DEFAULT();
    esp_wifi_init(&init);

    uint8_t mac[6] = {0};
    esp_wifi_get_mac(ESP_IF_WIFI_AP, mac);
    build_default_prefix(mac);
    if (vehicle_name_auto) {
        copy_str(vehicle_name, default_vehicle_prefix, sizeof(vehicle_name));
        build_auto_ssid(mac);
    } else {
        copy_str(ap_ssid, vehicle_name, sizeof(ap_ssid));
    }
}

static void wifi_start_ap(void) {
    tcpip_adapter_ip_info_t ip;
    IP4_ADDR(&ip.ip, AP_IP0, AP_IP1, AP_IP2, AP_IP3);
    IP4_ADDR(&ip.gw, AP_IP0, AP_IP1, AP_IP2, AP_IP3);
    IP4_ADDR(&ip.netmask, 255, 255, 255, 0);
    tcpip_adapter_dhcps_stop(TCPIP_ADAPTER_IF_AP);
    tcpip_adapter_set_ip_info(TCPIP_ADAPTER_IF_AP, &ip);
    tcpip_adapter_dhcps_start(TCPIP_ADAPTER_IF_AP);

    esp_wifi_set_mode(WIFI_MODE_AP);
    wifi_config_t ap = {0};
    copy_str((char *)ap.ap.ssid, ap_ssid, sizeof(ap.ap.ssid));
    ap.ap.ssid_len = strlen(ap_ssid);
    ap.ap.channel = (uint8_t)wifi_channel;
    ap.ap.authmode = WIFI_AUTH_OPEN;
    ap.ap.max_connection = 1;
    esp_wifi_set_config(ESP_IF_WIFI_AP, &ap);
    esp_wifi_set_max_tx_power(56);
    esp_wifi_start();
}

static void wifi_restart_ap(void) {
    stop_motors();
    motors_running = false;
    esp_wifi_stop();
    wifi_config_t ap = {0};
    copy_str((char *)ap.ap.ssid, ap_ssid, sizeof(ap.ap.ssid));
    ap.ap.ssid_len = strlen(ap_ssid);
    ap.ap.channel = (uint8_t)wifi_channel;
    ap.ap.authmode = WIFI_AUTH_OPEN;
    ap.ap.max_connection = 1;
    esp_wifi_set_config(ESP_IF_WIFI_AP, &ap);
    esp_wifi_start();
}

static void dns_task(void *arg) {
    (void)arg;
    int sock = socket(AF_INET, SOCK_DGRAM, IPPROTO_UDP);
    struct sockaddr_in a = {0};
    a.sin_family = AF_INET;
    a.sin_addr.s_addr = htonl(INADDR_ANY);
    a.sin_port = htons(ECOBOT_DNS_PORT);
    bind(sock, (struct sockaddr *)&a, sizeof(a));
    uint8_t buf[512];
    while (1) {
        struct sockaddr_in src;
        socklen_t sl = sizeof(src);
        int n = recvfrom(sock, buf, sizeof(buf), 0, (struct sockaddr *)&src, &sl);
        if (n >= 12 && !(buf[2] & 0x80)) {
            int p = 12;
            while (p < n && buf[p]) p += 1 + buf[p];
            p += 5;
            if (p + 16 <= (int)sizeof(buf)) {
                buf[2] = 0x81; buf[3] = 0x80; buf[6] = 0; buf[7] = 1;
                buf[8] = buf[9] = buf[10] = buf[11] = 0;
                uint8_t *r = buf + p;
                uint8_t ans[16] = {0xC0,0x0C,0,1,0,1,0,0,0,60,0,4,AP_IP0,AP_IP1,AP_IP2,AP_IP3};
                memcpy(r, ans, sizeof(ans));
                sendto(sock, buf, p + 16, 0, (struct sockaddr *)&src, sl);
            }
        }
    }
}

static void servo_task(void *arg) {
    (void)arg;
    gpio_out(SERVO_PAN_PIN);
    gpio_out(SERVO_TILT_PIN);
    while (1) {
        uint32_t pan = 544U + ((uint32_t)clamp_int(pan_angle, 0, 180) * (2400U - 544U)) / 180U;
        uint32_t tilt = 544U + ((uint32_t)clamp_int(tilt_angle, 0, 180) * (2400U - 544U)) / 180U;
        gpio_set_level((gpio_num_t)SERVO_PAN_PIN, 1); delay_us(pan); gpio_set_level((gpio_num_t)SERVO_PAN_PIN, 0);
        gpio_set_level((gpio_num_t)SERVO_TILT_PIN, 1); delay_us(tilt); gpio_set_level((gpio_num_t)SERVO_TILT_PIN, 0);
        vTaskDelay(pdMS_TO_TICKS(20));
    }
}

static void buzzer_task(void *arg) {
    (void)arg;
    gpio_out(BUZZER_SIREN);
    int level = 0;
    while (1) {
        uint32_t f = buzzer_freq;
        if (!f) {
            gpio_set_level((gpio_num_t)BUZZER_SIREN, 0);
            vTaskDelay(pdMS_TO_TICKS(5));
            continue;
        }
        level = !level;
        gpio_set_level((gpio_num_t)BUZZER_SIREN, level);
        delay_us(500000U / f);
    }
}

static void siren_update(void) {
    if (!siren_active) return;
    uint32_t n = now_ms(), elapsed = n - siren_start_ms;
    if (elapsed >= SIREN_CD_MS) {
        buzzer_freq = 0; siren_active = false; siren_silent = false; relay_state[1] = false;
        return;
    }
    if (n - siren_last_update_ms < SIREN_STEP_MS) return;
    siren_last_update_ms = n;
    uint32_t freq = 800;
    if (siren_mode == 0) {
        float t = (float)(elapsed % 2000U) / 2000.0f;
        freq = (uint32_t)(500.0f + (0.5f - 0.5f * cosf(t * 6.28318f)) * 700.0f);
    } else if (siren_mode == 1) {
        float t = (float)(elapsed % 200U) / 200.0f;
        freq = (uint32_t)(800.0f + (0.5f - 0.5f * cosf(t * 6.28318f)) * 800.0f);
    } else {
        uint32_t c = elapsed % 400U;
        if (c >= 300U) {
            if (!siren_silent) buzzer_freq = 0;
            siren_silent = true;
            return;
        }
        siren_silent = false;
        float t = (float)c / 300.0f;
        freq = (uint32_t)(600.0f + (0.5f - 0.5f * cosf(t * 6.28318f)) * 800.0f);
    }
    buzzer_freq = freq;
}

static void update_estop(void) {
#if CONFIG_ECOBOT_EMERGENCY_STOP_PIN >= 0
    int active = gpio_get_level((gpio_num_t)CONFIG_ECOBOT_EMERGENCY_STOP_PIN);
#if CONFIG_ECOBOT_EMERGENCY_STOP_ACTIVE_LOW
    active = !active;
#endif
    if (active) {
        emergency_stop_latched = true;
        stop_motors();
        motors_running = false;
        last_joy_x = last_joy_y = 0;
    } else if (emergency_stop_latched) {
        emergency_stop_latched = false;
        last_js_seq_valid = false;
        last_js_seq = 0;
    }
#endif
}

static void app_loop_task(void *arg) {
    (void)arg;
    while (1) {
        uint32_t n = now_ms();
        if (ota_enabled && n - ota_enabled_at_ms > OTA_ACTIVE_MS) ota_enabled = false;
        if (pending_reboot && n - reboot_at_ms >= 200U) esp_restart();
        if (pending_ap_restart && n - ap_restart_at_ms >= AP_RESTART_DELAY_MS) {
            pending_ap_restart = false;
            wifi_restart_ap();
        }
        check_lock_decay();
        update_estop();
        if (motors_running) {
            uint32_t elapsed = n - last_js_cmd_ms;
            if (elapsed > MOTOR_WATCHDOG_MS) {
                stop_motors(); motors_running = false; last_joy_x = last_joy_y = 0;
            } else if (n - last_motor_apply_ms >= MOTOR_APPLY_INTERVAL_MS) {
                last_motor_apply_ms = n;
                int rx = last_joy_x, ry = last_joy_y;
                if (elapsed > MOTOR_RAMP_MS) {
                    float fade = 1.0f - (float)(elapsed - MOTOR_RAMP_MS) / (float)(MOTOR_WATCHDOG_MS - MOTOR_RAMP_MS);
                    if (fade < 0.05f) fade = 0.0f;
                    rx = (int)((float)rx * fade);
                    ry = (int)((float)ry * fade);
                }
                if (!rx && !ry) { stop_motors(); motors_running = false; last_joy_x = last_joy_y = 0; }
                else drive_from_joystick(rx, ry);
            }
        }
        if (relay_timer[0] && n - relay_timer[0] >= CANNON_MS) { relay_set(0, false); relay_timer[0] = 0; }
        if (relay_timer[3] && n - relay_timer[3] >= FIRE_IR_MS) { relay_set(3, false); relay_timer[3] = 0; relay_state[3] = false; }
        siren_update();
        vTaskDelay(pdMS_TO_TICKS(5));
    }
}

static void hardware_init(void) {
    motor_pwm_init();
#if BOARD_L293D
    gpio_out(DIR_LEFT); gpio_out(DIR_RIGHT);
#endif
    for (int i = 0; i < relay_count; i++) if (i != 1) { gpio_out(relay_pins[i]); gpio_set_level((gpio_num_t)relay_pins[i], 0); }
#if CONFIG_ECOBOT_EMERGENCY_STOP_PIN >= 0
    gpio_config_t e = {0};
    e.pin_bit_mask = 1ULL << CONFIG_ECOBOT_EMERGENCY_STOP_PIN;
    e.mode = GPIO_MODE_INPUT;
    e.pull_up_en = CONFIG_ECOBOT_EMERGENCY_STOP_ACTIVE_LOW ? GPIO_PULLUP_ENABLE : GPIO_PULLUP_DISABLE;
    e.pull_down_en = CONFIG_ECOBOT_EMERGENCY_STOP_ACTIVE_LOW ? GPIO_PULLDOWN_DISABLE : GPIO_PULLDOWN_ENABLE;
    gpio_config(&e);
#endif
    stop_motors();
}

void app_main(void) {
    nvs_flash_init();
    nvs_open("ecobot", NVS_READWRITE, &nvs_cfg);
    storage_load();
    verify_web_content();

    tcpip_adapter_init();
    esp_event_loop_init(wifi_event, NULL);
    wifi_init_with_ssid();
    hardware_init();
    wifi_start_ap();

    xTaskCreate(dns_task, "dns", 3072, NULL, 4, NULL);
    xTaskCreate(servo_task, "servo", 2048, NULL, 5, NULL);
    xTaskCreate(buzzer_task, "buzzer", 2048, NULL, 4, NULL);
    http_start();
    xTaskCreate(app_loop_task, "ecobot_loop", 4096, NULL, 5, NULL);

    printf("[%s] ready SSID=%s URL=http://192.168.4.1/\n", LOG_TAG, ap_ssid);
}
