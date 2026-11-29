#include <math.h>
#include <stdbool.h>
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <errno.h>
#include <limits.h>

#include "freertos/FreeRTOS.h"
#include "freertos/task.h"
#include "freertos/semphr.h"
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
#include "control.h"
#include "query.h"
#include "dns.h"
#include "api.h"
#include "pulse.h"
#include "driver/hw_timer.h"
#include "esp8266/gpio_struct.h"
#include "esp8266/timer_struct.h"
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
static nvs_handle nvs_cfg;
static SemaphoreHandle_t state_mutex;
/* Owned exclusively by the HTTP task. Release before any socket I/O. */
static bool http_state_locked;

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
static char robot_id[13];

static bool web_content_ok;
static bool relay_state[4];
static uint32_t relay_timer[4];
static bool siren_active, siren_silent;
static uint32_t siren_start_ms, siren_last_update_ms, buzzer_freq;
static uint8_t siren_mode;
static pulse_t pulse;
static volatile uint32_t pulse_pan = 1472, pulse_tilt = 1472, pulse_half;
static volatile bool pulse_enabled = true;

static int pan_angle = 90, tilt_angle = 90;
static bool motors_running;
static int last_joy_x, last_joy_y;
static uint32_t last_js_cmd_ms, last_motor_apply_ms;
static bool emergency_stop_latched;
static slew_state_t slew_l = {0, true, 0}, slew_r = {0, true, 0};

static control_t control;
static uint32_t session_serial;
static bool pending_ap_restart, pending_reboot, ota_enabled;
static uint32_t ap_restart_at_ms, reboot_at_ms, ota_enabled_at_ms;
static bool ota_busy;
static uint32_t ota_cid, ota_sid;

static const char *const prefix_names[] = {
    "Topolino", "Minni", "Paperino", "Paperina", "Pippo", "Pluto", "Orazio", "Clarabella",
    "Paperone", "QuiQuoQua", "Archimede", "Gastone", "Amelia", "Rockerduck", "Gambadilegno", "MacchiaNera",
    "Cip", "Ciop", "Simba", "Nala", "Timon", "Pumbaa", "Mufasa", "Rafiki",
    "Stitch", "Lilo", "Moana", "Maui", "Elsa", "Anna", "Woody", "Buzz", "WallE", "Eve"
};

static uint32_t now_ms(void) {
    return (uint32_t)(xTaskGetTickCount() * portTICK_PERIOD_MS);
}

static int clamp_int(int v, int lo, int hi) {
    return v < lo ? lo : (v > hi ? hi : v);
}

static float clamp_float(float v, float lo, float hi) {
    return v < lo ? lo : (v > hi ? hi : v);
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
    bool control_ok = crc32_calc(control_js, control_js_SIZE) == control_js_CRC;
    bool update_ok = crc32_calc(update_page, update_page_SIZE) == update_page_CRC;
    web_content_ok = html_ok && js_ok && control_ok && update_ok;
    if (CONFIG_ECOBOT_DEBUG_SERIAL) printf("[%s] web content html=%s js=%s\n", LOG_TAG, html_ok ? "OK" : "FAIL", js_ok ? "OK" : "FAIL");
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
    if (m.pwm_l) gpio_set_level((gpio_num_t)DIR_LEFT, m.dir_l ? 1 : 0);
    if (m.pwm_r) gpio_set_level((gpio_num_t)DIR_RIGHT, m.dir_r ? 0 : 1);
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
    pwm_start(); /* Commit both bridge inputs together, including direction changes. */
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

static void stop_drive(void) {
    stop_motors();
    motors_running = false;
    last_joy_x = last_joy_y = 0;
}

static void end_control(void) {
    stop_drive();
    control_end(&control);
    if (!ota_busy) ota_enabled = false;
}

static void http_unlock(void) {
    if (http_state_locked) {
        http_state_locked = false;
        xSemaphoreGive(state_mutex);
    }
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
    char stored[ECOBOT_MAX_NAME_LEN + 1];
    size_t len = sizeof(stored);
    /* A stored name is the SSID chosen with /rename, also when it equals the default. */
    if (nvs_get_str(nvs_cfg, "name", stored, &len) == ESP_OK && ecobot_name_ok(stored)) {
        copy_str(vehicle_name, stored, sizeof(vehicle_name));
        vehicle_name_auto = false;
    }
    drive_blob_t b;
    len = sizeof(b);
    if (nvs_get_blob(nvs_cfg, "drive", &b, &len) == ESP_OK && len == sizeof(b) &&
        isfinite(b.expo) && isfinite(b.turn_mix) && isfinite(b.spin_band)) {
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

static esp_err_t storage_save_name(const char *name) {
    esp_err_t result = nvs_set_str(nvs_cfg, "name", name);
    return result == ESP_OK ? nvs_commit(nvs_cfg) : result;
}

static esp_err_t storage_save_drive(const drive_cfg_t *cfg, int channel) {
    drive_blob_t b = {
        .pwm_min = cfg->pwm_min_move,
        .dead_zone = cfg->dead_zone,
        .slew_rate = cfg->slew_rate,
        .brake_zero = cfg->brake_zero,
        .wifi_ch = channel,
        .expo = cfg->expo_curve,
        .turn_mix = cfg->turn_mix,
        .spin_band = cfg->spin_band,
        .flags = (cfg->invert_left ? 1 : 0) | (cfg->invert_right ? 2 : 0) | (cfg->invert_steering ? 4 : 0),
    };
    esp_err_t result = nvs_set_blob(nvs_cfg, "drive", &b, sizeof(b));
    return result == ESP_OK ? nvs_commit(nvs_cfg) : result;
}

static void http_send(httpd_req_t *req, int status, const char *type, const char *body) {
    http_unlock();
    char st[32];
    const char *reason = "OK";
    if (status == 204) reason = "No Content";
    else if (status == 302) reason = "Found";
    else if (status == 400) reason = "Bad Request";
    else if (status == 403) reason = "Forbidden";
    else if (status == 404) reason = "Not Found";
    else if (status == 409) reason = "Conflict";
    else if (status == 411) reason = "Length Required";
    else if (status == 413) reason = "Payload Too Large";
    else if (status == 415) reason = "Unsupported Media Type";
    else if (status == 423) reason = "Locked";
    else if (status == 500) reason = "Internal Server Error";
    else if (status == 503) reason = "Service Unavailable";
    snprintf(st, sizeof(st), "%d %s", status, reason);
    httpd_resp_set_status(req, st);
    httpd_resp_set_type(req, type ? type : "text/plain");
    httpd_resp_set_hdr(req, "Connection", "close");
    httpd_resp_send(req, body ? body : "", body ? strlen(body) : 0);
}

static void no_cache(httpd_req_t *req) {
    httpd_resp_set_hdr(req, "Cache-Control", "no-cache, no-store, must-revalidate");
    httpd_resp_set_hdr(req, "Pragma", "no-cache");
}

static int qstr(httpd_req_t *req, const char *key, char *out, size_t out_len) {
    size_t len = httpd_req_get_url_query_len(req) + 1;
    if (len <= 1 || len > 1024) return 0;
    char *buf = malloc(len * 2);
    if (!buf) return 0;
    char *raw = buf + len;
    int ok = httpd_req_get_url_query_str(req, buf, len) == ESP_OK &&
        httpd_query_key_value(buf, key, raw, len) == ESP_OK && ecobot_decode(raw, out, out_len);
    free(buf);
    return ok;
}

static bool qhas(httpd_req_t *req, const char *key) {
    size_t len = httpd_req_get_url_query_len(req) + 1;
    if (len <= 1 || len > 1024) return false;
    char *buf = malloc(len), probe[2];
    if (!buf) return false;
    bool found = false;
    if (httpd_req_get_url_query_str(req, buf, len) == ESP_OK) {
        esp_err_t r = httpd_query_key_value(buf, key, probe, sizeof(probe));
        found = r == ESP_OK || r == ESP_ERR_HTTPD_RESULT_TRUNC;
    }
    free(buf);
    return found;
}

static int qint(httpd_req_t *req, const char *key, int def, bool *present) {
    char b[32];
    if (!qstr(req, key, b, sizeof(b))) {
        if (present) *present = false;
        return def;
    }
    if (present) *present = true;
    char *end;
    errno = 0;
    long value = strtol(b, &end, 10);
    return errno || !b[0] || *end || value < INT_MIN || value > INT_MAX ? def : (int)value;
}

static float qfloat(httpd_req_t *req, const char *key, float def, bool *present) {
    char b[32];
    if (!qstr(req, key, b, sizeof(b))) {
        if (present) *present = false;
        return def;
    }
    if (present) *present = true;
    char *end;
    float value = strtof(b, &end);
    return b[0] && !*end && isfinite(value) ? value : def;
}

static uint32_t req_hex(httpd_req_t *req, const char *key) {
    char value[10], *end;
    if (!qstr(req, key, value, sizeof(value)) || !value[0] ||
        strspn(value, "0123456789abcdefABCDEF") != strlen(value)) return 0;
    errno = 0;
    unsigned long n = strtoul(value, &end, 16);
    return errno || *end || n > UINT32_MAX ? 0 : (uint32_t)n;
}

static void check_lock_decay(void) {
    if (!ota_busy && control_expired(&control, now_ms(), LOCK_TIMEOUT_MS)) end_control();
}

static bool verify_lock(httpd_req_t *req) {
    check_lock_decay();
    if (ota_busy || pending_reboot || pending_ap_restart) {
        http_send(req, 409, "text/plain", "BUSY");
        return false;
    }
    if (!control_owner(&control, req_hex(req, "cid"), req_hex(req, "sid"))) {
        http_send(req, 423, "text/plain", "LOCKED");
        return false;
    }
    control.seen_ms = now_ms();
    return true;
}

static bool control_session_active(void) {
    return control.active || motors_running || ota_busy;
}

static void redirect_launch(httpd_req_t *req) {
    http_unlock();
    httpd_resp_set_status(req, "302 Found");
    httpd_resp_set_hdr(req, "Location", "http://192.168.4.1/launch");
    no_cache(req);
    httpd_resp_send(req, "", 0);
}

static esp_err_t h_html(httpd_req_t *req) {
    http_unlock();
    if (!web_content_ok) {
        http_send(req, 503, "text/plain", "WEB_CONTENT_CRC");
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
    http_unlock();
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
    if (ota_enabled) { http_send(req, 409, "text/plain", "OTA_ARMED"); return ESP_OK; }
    int x = qint(req, "x", INT_MIN, NULL), y = qint(req, "y", INT_MIN, NULL);
    int seq = qint(req, "seq", 0, NULL);
    if (x < -100 || x > 100 || y < -100 || y > 100 || seq < 1 || seq > 65535) {
        http_send(req, 400, "text/plain", "INVALID");
        return ESP_OK;
    }
    bool stop = x == 0 && y == 0;
    char response[96];
    /* Even a duplicated STOP stops; it never moves the sequence barrier backwards. */
    if (stop) stop_drive();
    bool fresh = control_sequence(&control, (uint16_t)seq);
    if (emergency_stop_latched && !stop) {
        ack(response, sizeof(response), "ESTOP", seq, 0, 0);
        http_send(req, 423, "text/plain", response);
    } else if (!fresh && !stop) {
        ack(response, sizeof(response), "OLD", seq, x, y);
        http_send(req, 409, "text/plain", response);
    } else {
        last_joy_x = x; last_joy_y = y;
        last_js_cmd_ms = now_ms();
        if (!stop) drive_from_joystick(x, y);
        motors_running = abs(x) > drive_cfg.dead_zone || abs(y) > drive_cfg.dead_zone;
        ack(response, sizeof(response), stop ? "STOP" : "ACK", seq, x, y);
        http_send(req, 200, "text/plain", response);
    }
    return ESP_OK;
}

static esp_err_t h_servo(httpd_req_t *req) {
    no_cache(req);
    if (!verify_lock(req)) return ESP_OK;
    if (ota_enabled) { http_send(req, 409, "text/plain", "OTA_ARMED"); return ESP_OK; }
    bool has_pan, has_tilt;
    int pan = qint(req, "pan", INT_MIN, &has_pan), tilt = qint(req, "tilt", INT_MIN, &has_tilt);
    if ((!has_pan && !has_tilt) || (has_pan && (pan < 0 || pan > 180)) ||
        (has_tilt && (tilt < 0 || tilt > 180))) {
        http_send(req, 400, "text/plain", "INVALID_SERVO");
        return ESP_OK;
    }
    if (has_pan) pan_angle = pan;
    if (has_tilt) tilt_angle = tilt;
    char response[40];
    snprintf(response, sizeof(response), "OK;pan=%d;tilt=%d", pan_angle, tilt_angle);
    http_send(req, 200, "text/plain", response);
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
    if (ota_enabled) { http_send(req, 409, "text/plain", "OTA_ARMED"); return ESP_OK; }
    bool present;
    int t = qint(req, "type", 0, &present);
    if (!present) {
        http_send(req, 400, "text/plain", "TYPE_REQUIRED");
        return ESP_OK;
    }
#ifndef LIGHTS_FIREIR_ENABLED
    if (t == 3 || t == 4) {
        http_send(req, 503, "text/plain", "ACTION_UNAVAILABLE");
        return ESP_OK;
    }
#endif
    int idx = t - 1;
    if (idx < 0 || idx >= relay_count) {
        http_send(req, 400, "text/plain", "ACTION_UNKNOWN");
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

/* Legacy direction endpoints remain, but cannot bypass session/sequence safety. */
static esp_err_t h_move(httpd_req_t *req) {
    if (qint(req, "S", 0, NULL)) { end_control(); http_send(req, 200, "text/plain", "STOP"); }
    else http_send(req, 400, "text/plain", "USE_JS_DATA_WITH_SESSION_AND_SEQUENCE");
    return ESP_OK;
}

static esp_err_t h_rename(httpd_req_t *req) {
    no_cache(req);
    if (!verify_lock(req)) return ESP_OK;
    stop_drive();
    char n[ECOBOT_MAX_NAME_LEN + 1];
    bool present = qhas(req, "name");
    if (!present || (qstr(req, "name", n, sizeof(n)) && !n[0])) {
        http_send(req, 400, "text/plain", "NAME_REQUIRED");
        return ESP_OK;
    }
    /* Over-long and malformed percent-encoded values fail qstr. */
    if (!qstr(req, "name", n, sizeof(n)) || !ecobot_name_ok(n)) {
        http_send(req, 400, "text/plain", "NAME_INVALID");
        return ESP_OK;
    }
    if (storage_save_name(n) != ESP_OK) { http_send(req, 500, "text/plain", "STORAGE_FAILED"); return ESP_OK; }
    copy_str(vehicle_name, n, sizeof(vehicle_name));
    vehicle_name_auto = false;
    copy_str(ap_ssid, vehicle_name, sizeof(ap_ssid));
    char r[48];
    snprintf(r, sizeof(r), "OK:%s", vehicle_name);
    pending_ap_restart = true;
    ap_restart_at_ms = now_ms();
    http_send(req, 200, "text/plain", r);
    return ESP_OK;
}

static esp_err_t h_reboot(httpd_req_t *req) {
    no_cache(req);
    if (!verify_lock(req)) return ESP_OK;
    stop_drive();
    stop_motors();
    motors_running = false;
    buzzer_freq = 0;
    siren_active = false;
    for (int i = 0; i < relay_count; i++) if (i != 1) relay_set(i, false);
    pending_reboot = true;
    reboot_at_ms = now_ms();
    http_send(req, 200, "text/plain", "REBOOTING...");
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
    if (!verify_lock(req)) return ESP_OK;
    stop_drive();
    int old_channel = wifi_channel;
    drive_cfg_t next = drive_cfg;
    next.pwm_min_move = qint(req, "pwmMin", -1, NULL);
    next.dead_zone = qint(req, "deadZone", -1, NULL);
    next.expo_curve = qfloat(req, "expo", NAN, NULL);
    next.turn_mix = qfloat(req, "turnMix", NAN, NULL);
    next.spin_band = qfloat(req, "spinBand", NAN, NULL);
    next.slew_rate = qint(req, "slewRate", -1, NULL);
    next.brake_zero = qint(req, "brakeZero", -1, NULL);
    int channel = qint(req, "wifiChannel", -1, NULL);
    int inv_l = qint(req, "invertLeft", -1, NULL), inv_r = qint(req, "invertRight", -1, NULL);
    int inv_s = qint(req, "invertSteering", -1, NULL);
    if (next.pwm_min_move < 0 || next.pwm_min_move > 200 || next.dead_zone < 0 || next.dead_zone > 50 ||
        !isfinite(next.expo_curve) || next.expo_curve < .5f || next.expo_curve > 3.f ||
        !isfinite(next.turn_mix) || next.turn_mix < .1f || next.turn_mix > 1.f ||
        !isfinite(next.spin_band) || next.spin_band < 0.f || next.spin_band > .5f ||
        next.slew_rate < 600 || next.slew_rate > 3000 || next.brake_zero < 0 || next.brake_zero > 50 ||
        channel < 1 || channel > 13 || inv_l < 0 || inv_l > 1 || inv_r < 0 || inv_r > 1 || inv_s < 0 || inv_s > 1) {
        http_send(req, 400, "text/plain", "INVALID_DRIVE_CONFIG"); return ESP_OK;
    }
    next.invert_left = inv_l; next.invert_right = inv_r; next.invert_steering = inv_s;
    if (storage_save_drive(&next, channel) != ESP_OK) { http_send(req, 500, "text/plain", "STORAGE_FAILED"); return ESP_OK; }
    drive_cfg = next; wifi_channel = channel;
    if (wifi_channel != old_channel) {
        pending_ap_restart = true;
        ap_restart_at_ms = now_ms();
        http_send(req, 200, "text/plain", "OK:CH_CHANGED");
    } else {
        http_send(req, 200, "text/plain", "OK");
    }
    return ESP_OK;
}

static esp_err_t h_lock(httpd_req_t *req) {
    no_cache(req);
    check_lock_decay();
    uint32_t cid = req_hex(req, "cid");
    if (!cid) { http_send(req, 400, "text/plain", "CID_REQUIRED"); return ESP_OK; }
    if (qint(req, "release", 0, NULL)) {
        if (!verify_lock(req)) return ESP_OK;
        end_control();
        http_send(req, 200, "text/plain", "RELEASED");
    } else if (ota_busy || pending_reboot || pending_ap_restart) {
        http_send(req, 409, "text/plain", "BUSY");
    } else if (control.active && control.cid != cid) {
        http_send(req, 423, "text/plain", "LOCKED");
    } else {
        if (!control.active) {
            stop_drive();
            if (!++session_serial) ++session_serial;
            control_begin(&control, cid, session_serial, now_ms());
        }
        control.seen_ms = now_ms();
        char response[96];
        snprintf(response, sizeof(response), "OK;sid=%08lx;seq=%u;protocol=%d",
                 (unsigned long)control.sid, control.seq, ECOBOT_PROTOCOL);
        http_send(req, 200, "text/plain", response);
    }
    return ESP_OK;
}

static esp_err_t h_stop(httpd_req_t *req) {
    no_cache(req);
    end_control();
    http_send(req, 200, "text/plain", "STOP");
    return ESP_OK;
}

#if BOARD_L293D
static const char board_id[] = "esp12e_l293d";
#elif BOARD_D1MINI
static const char board_id[] = "d1mini_dual_pwm";
#else
static const char board_id[] = "d1mini_mx1919";
#endif
#ifdef LIGHTS_FIREIR_ENABLED
#define ACTION_LIST "1,2,3,4"
#else
#define ACTION_LIST "1,2"
#endif

/* Static capabilities: a client reads them once per connection. Fields are only ever added. */
static esp_err_t h_info(httpd_req_t *req) {
    const esp_partition_t *part = esp_ota_get_next_update_partition(NULL);
    char version[sizeof(esp_ota_get_app_description()->version)];
    copy_str(version, esp_ota_get_app_description()->version, sizeof(version));
    for (char *c = version; *c; c++) if (*c == '"' || *c == '\\' || (unsigned char)*c < 0x20) *c = '_';
    char result[640];
    int n = snprintf(result, sizeof(result),
             "{\"protocol\":%d,\"protocolRevision\":%d,\"board\":\"%s\",\"version\":\"%s\","
             "\"id\":\"%s\",\"name\":\"%s\",\"ssid\":\"%s\",\"otaMaxBytes\":%lu,\"watchdogMs\":%u,"
             "\"rampMs\":%u,\"lockTimeoutMs\":%u,\"maxClients\":%d,\"debugSerial\":%s,"
             "\"emergencyStop\":%s,\"actions\":[" ACTION_LIST "],"
             "\"features\":[\"status\",\"servo\",\"actions\",\"drive\",\"rename\",\"reboot\",\"ota\"]}",
             ECOBOT_PROTOCOL, ECOBOT_PROTOCOL_REVISION, board_id, version, robot_id, vehicle_name, ap_ssid,
             (unsigned long)(part ? part->size : 0), MOTOR_WATCHDOG_MS, MOTOR_RAMP_MS, LOCK_TIMEOUT_MS,
             ECOBOT_MAX_STATIONS, CONFIG_ECOBOT_DEBUG_SERIAL ? "true" : "false",
             CONFIG_ECOBOT_EMERGENCY_STOP_PIN >= 0 ? "true" : "false");
    no_cache(req);
    if (n < 0 || n >= (int)sizeof(result)) http_send(req, 500, "text/plain", "INFO_OVERFLOW");
    else http_send(req, 200, "application/json", result);
    return ESP_OK;
}

/* Dynamic state in one read-only request. It never refreshes or takes the lock. */
static esp_err_t h_status(httpd_req_t *req) {
    no_cache(req);
    check_lock_decay();
    bool self = control_owner(&control, req_hex(req, "cid"), req_hex(req, "sid"));
    char result[360], seq[16] = "";
    if (self) snprintf(seq, sizeof(seq), ",\"seq\":%u", control.seq);
    int n = snprintf(result, sizeof(result),
             "{\"protocol\":%d,\"control\":\"%s\"%s,\"estop\":%s,\"moving\":%s,\"x\":%d,\"y\":%d,"
             "\"ota\":\"%s\",\"busy\":%s,\"pan\":%d,\"tilt\":%d,",
             ECOBOT_PROTOCOL, !control.active ? "free" : self ? "self" : "other", seq,
             emergency_stop_latched ? "true" : "false", motors_running ? "true" : "false",
             last_joy_x, last_joy_y, ota_busy ? "busy" : ota_enabled ? "armed" : "idle",
             pending_reboot || pending_ap_restart ? "true" : "false", pan_angle, tilt_angle);
    for (int i = 0; i < relay_count && n > 0 && n < (int)sizeof(result); i++)
        n += snprintf(result + n, sizeof(result) - n, "\"f%d\":%s,", i + 1, relay_state[i] ? "true" : "false");
    if (n > 0 && n < (int)sizeof(result))
        n += snprintf(result + n, sizeof(result) - n, "\"uptimeMs\":%lu,\"freeHeap\":%lu}",
                      (unsigned long)now_ms(), (unsigned long)esp_get_free_heap_size());
    if (n < 0 || n >= (int)sizeof(result)) http_send(req, 500, "text/plain", "STATUS_OVERFLOW");
    else http_send(req, 200, "application/json", result);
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

static void stop_outputs(void) {
    stop_drive();
    pulse_half = 0;
    buzzer_freq = 0; siren_active = false; siren_silent = false;
    for (int i = 0; i < relay_count; ++i) {
        if (i != 1) relay_set(i, false);
        relay_state[i] = false; relay_timer[i] = 0;
    }
}

static esp_err_t h_update_page(httpd_req_t *req) {
    http_unlock();
    no_cache(req);
    httpd_resp_set_type(req, "text/html; charset=utf-8");
    httpd_resp_set_hdr(req, "Content-Encoding", "gzip");
    return httpd_resp_send(req, (const char *)update_page, update_page_SIZE);
}

static esp_err_t h_ota_get(httpd_req_t *req) {
    if (!verify_lock(req)) return ESP_OK;
    stop_outputs();
    ota_enabled = true; ota_enabled_at_ms = now_ms();
    ota_cid = control.cid; ota_sid = control.sid;
    http_send(req, 200, "text/plain", "OTA_READY");
    return ESP_OK;
}

static esp_err_t h_ota_post(httpd_req_t *req) {
    if (!verify_lock(req)) return ESP_OK;
    if (!ota_enabled || now_ms() - ota_enabled_at_ms > OTA_ACTIVE_MS ||
        ota_cid != control.cid || ota_sid != control.sid) {
        http_send(req, 403, "text/plain", "OTA_DISABLED"); return ESP_OK;
    }
    const esp_partition_t *part = esp_ota_get_next_update_partition(NULL);
    char type[64];
    if (httpd_req_get_hdr_value_str(req, "Content-Type", type, sizeof(type)) != ESP_OK ||
        !ecobot_octet_stream(type)) {
        http_send(req, 415, "text/plain", "OCTET_STREAM_REQUIRED"); return ESP_OK;
    }
    /* Chunked bodies have no length to validate before erasing flash. */
    if (!req->content_len) { http_send(req, 411, "text/plain", "LENGTH_REQUIRED"); return ESP_OK; }
    if (!part || req->content_len < 32 || req->content_len > part->size) {
        http_send(req, 413, "text/plain", "INVALID_SIZE"); return ESP_OK;
    }
    stop_outputs();
    ota_busy = true; ota_enabled = false;
    pulse_enabled = false;
    hw_timer_disarm();
    GPIO.out_w1tc = PULSE_PAN | PULSE_TILT | PULSE_BUZZ;
    http_unlock(); /* Flash/network waits must never block the control task. */
    esp_ota_handle_t ota = 0;
    bool begun = false;
    const char *reason = NULL;
    char buf[1024];
    size_t remaining = req->content_len;
    uint32_t started = now_ms(), stalls = 0;
    while (remaining && !reason) {
        if (now_ms() - started > OTA_ACTIVE_MS) { reason = "TIMEOUT"; break; }
        int n = httpd_req_recv(req, buf, remaining > sizeof(buf) ? sizeof(buf) : remaining);
        /* A short Wi-Fi stall is retried; a silent client is dropped after a few receive timeouts. */
        if (n == HTTPD_SOCK_ERR_TIMEOUT && ++stalls < OTA_MAX_STALLS) continue;
        if (n <= 0) { reason = n == HTTPD_SOCK_ERR_TIMEOUT ? "TIMEOUT" : "RECEIVE"; break; }
        stalls = 0;
        if (!begun) {
            /* esp_ota_end validates the complete ESP8266 image/checksum. */
            if ((uint8_t)buf[0] != 0xe9) { reason = "NOT_ESP8266_IMAGE"; break; }
            if (esp_ota_begin(part, req->content_len, &ota) != ESP_OK) { reason = "FLASH_BEGIN"; break; }
            begun = true;
        }
        if (esp_ota_write(ota, buf, n) != ESP_OK) { reason = "FLASH_WRITE"; break; }
        remaining -= n;
    }
    /* v3.4 has no esp_ota_abort. end frees its handle even when validation fails. */
    if (begun && esp_ota_end(ota) != ESP_OK && !reason) reason = "IMAGE_INVALID";
    if (!reason && (!begun || remaining)) reason = "INCOMPLETE";
    esp_app_desc_t incoming;
    if (!reason && esp_ota_get_partition_description(part, &incoming) != ESP_OK) reason = "IMAGE_INVALID";
    if (!reason && memcmp(incoming.project_name, esp_ota_get_app_description()->project_name,
                          sizeof(incoming.project_name)) != 0) reason = "WRONG_BOARD";
    if (!reason && esp_ota_set_boot_partition(part) != ESP_OK) reason = "BOOT_PARTITION";
    bool good = !reason;
    xSemaphoreTake(state_mutex, portMAX_DELAY);
    http_state_locked = true;
    ota_busy = false;
    pulse = (pulse_t){0};
    pulse_enabled = true;
    hw_timer_alarm_us(100, false);
    end_control();
    if (good) { pending_reboot = true; reboot_at_ms = now_ms(); }
    char response[48] = "OK:REBOOTING";
    if (!good) snprintf(response, sizeof(response), "OTA_FAILED;reason=%s", reason);
    http_send(req, good ? 200 : 400, "text/plain", response);
    return ESP_OK;
}

static esp_err_t h_control_js(httpd_req_t *req) {
    http_unlock();
    no_cache(req);
    httpd_resp_set_type(req, "application/javascript");
    httpd_resp_set_hdr(req, "Content-Encoding", "gzip");
    return httpd_resp_send(req, (const char *)control_js, control_js_SIZE);
}

#define ECOBOT_RESERVED_SOCKETS 4
_Static_assert(CONFIG_LWIP_MAX_SOCKETS - ECOBOT_RESERVED_SOCKETS >= 3, "Too few lwIP sockets for HTTP clients");

typedef esp_err_t (*handler_t)(httpd_req_t *req);
static esp_err_t dispatch(httpd_req_t *req) {
    xSemaphoreTake(state_mutex, portMAX_DELAY);
    http_state_locked = true;
    esp_err_t result = ((handler_t)req->user_ctx)(req);
    http_unlock();
    return result;
}

static void route(const char *uri, httpd_method_t method, handler_t handler) {
    httpd_uri_t r = {.uri = uri, .method = method, .handler = dispatch, .user_ctx = (void *)handler};
    ESP_ERROR_CHECK(httpd_register_uri_handler(web_server, &r));
}

static void http_start(void) {
    httpd_config_t cfg = HTTPD_DEFAULT_CONFIG();
    cfg.server_port = ECOBOT_HTTP_PORT;
    /* lwIP sockets also serve httpd listen/ctrl/msg and captive DNS. Without this bound accept()
     * fails once clients exceed the real pool and the server spins; LRU purge recycles sockets
     * left half-open by phones that walked away, so a new client and its STOP always get in. */
    cfg.max_open_sockets = CONFIG_LWIP_MAX_SOCKETS - ECOBOT_RESERVED_SOCKETS;
    cfg.lru_purge_enable = true;
    cfg.max_uri_handlers = 40;
    cfg.recv_wait_timeout = 2;
    cfg.send_wait_timeout = 2;
    cfg.stack_size = 6144;
    ESP_ERROR_CHECK(httpd_start(&web_server, &cfg));
    route("/", HTTP_GET, h_html);
    route("/control.js", HTTP_GET, h_control_js);
    route("/getinfo", HTTP_GET, h_info);
    route("/status", HTTP_GET, h_status);
    route("/joystick.html", HTTP_GET, h_html);
    route("/virtualjoystick.js", HTTP_GET, h_vjoy);
    route("/jsData.html", HTTP_GET, h_jsdata);
    route("/servo", HTTP_GET, h_servo);
    route("/action", HTTP_GET, h_action);
    route("/move", HTTP_GET, h_move);
    route("/movedir", HTTP_GET, h_move);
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
    route("/update", HTTP_GET, h_update_page);
    route("/update", HTTP_POST, h_ota_post);
    route("/generate_204", HTTP_GET, h_captive_android);
    route("/gen_204", HTTP_GET, h_captive_android);
    route("/hotspot-detect.html", HTTP_GET, h_captive_success);
    route("/library/test/success.html", HTTP_GET, h_captive_success);
    route("/connecttest.txt", HTTP_GET, h_captive_success);
    route("/ncsi.txt", HTTP_GET, h_captive_success);
    route("/favicon.ico", HTTP_GET, h_captive_android);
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
    snprintf(robot_id, sizeof(robot_id), "%02x%02x%02x%02x%02x%02x", mac[0], mac[1], mac[2], mac[3], mac[4], mac[5]);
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
    memcpy(ap.ap.ssid, ap_ssid, strlen(ap_ssid));
    ap.ap.ssid_len = strlen(ap_ssid);
    ap.ap.channel = (uint8_t)wifi_channel;
    ap.ap.authmode = WIFI_AUTH_OPEN;
    ap.ap.max_connection = ECOBOT_MAX_STATIONS;
    esp_wifi_set_config(ESP_IF_WIFI_AP, &ap);
    esp_wifi_set_max_tx_power(56);
    esp_wifi_start();
}

static void wifi_restart_ap(void) {
    stop_motors();
    motors_running = false;
    esp_wifi_stop();
    wifi_config_t ap = {0};
    memcpy(ap.ap.ssid, ap_ssid, strlen(ap_ssid));
    ap.ap.ssid_len = strlen(ap_ssid);
    ap.ap.channel = (uint8_t)wifi_channel;
    ap.ap.authmode = WIFI_AUTH_OPEN;
    ap.ap.max_connection = ECOBOT_MAX_STATIONS;
    esp_wifi_set_config(ESP_IF_WIFI_AP, &ap);
    esp_wifi_start();
}

static void dns_task(void *arg) {
    (void)arg;
    int sock = socket(AF_INET, SOCK_DGRAM, IPPROTO_UDP);
    if (sock < 0) { vTaskDelete(NULL); return; }
    struct sockaddr_in a = {0};
    a.sin_family = AF_INET;
    a.sin_addr.s_addr = htonl(INADDR_ANY);
    a.sin_port = htons(ECOBOT_DNS_PORT);
    if (bind(sock, (struct sockaddr *)&a, sizeof(a)) < 0) { close(sock); vTaskDelete(NULL); return; }
    uint8_t buf[512];
    while (1) {
        struct sockaddr_in src;
        socklen_t sl = sizeof(src);
        int n = recvfrom(sock, buf, sizeof(buf), 0, (struct sockaddr *)&src, &sl);
        if (n <= 0) { vTaskDelay(pdMS_TO_TICKS(20)); continue; }
        size_t length = ecobot_dns_reply(buf, (size_t)n, sizeof(buf));
        if (length) sendto(sock, buf, length, 0, (struct sockaddr *)&src, sl);
    }
}

static void IRAM_ATTR pulse_isr(void *arg) {
    (void)arg;
    if (!pulse_enabled) { GPIO.out_w1tc = PULSE_PAN | PULSE_TILT | PULSE_BUZZ; return; }
    pulse_event_t event = pulse_step(&pulse, pulse_pan, pulse_tilt, pulse_half);
    GPIO.out_w1tc = event.clear;
    GPIO.out_w1ts = event.set;
    /* FRC1 configured at APB/16 = 5 MHz. Motor PWM uses the separate WDEV timer. */
    frc1.load.data = event.delay * 5;
    frc1.ctrl.en = 1;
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
        end_control();
    }
#endif
}

static void app_loop_task(void *arg) {
    (void)arg;
    while (1) {
        xSemaphoreTake(state_mutex, portMAX_DELAY);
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
                end_control();
            } else if (n - last_motor_apply_ms >= MOTOR_APPLY_INTERVAL_MS) {
                last_motor_apply_ms = n;
                int rx = last_joy_x, ry = last_joy_y;
                if (elapsed > MOTOR_RAMP_MS) {
                    float fade = 1.0f - (float)(elapsed - MOTOR_RAMP_MS) / (float)(MOTOR_WATCHDOG_MS - MOTOR_RAMP_MS);
                    if (fade < 0.05f) fade = 0.0f;
                    rx = (int)((float)rx * fade);
                    ry = (int)((float)ry * fade);
                }
                if (!rx && !ry) { end_control(); }
                else drive_from_joystick(rx, ry);
            }
        }
        if (relay_timer[0] && n - relay_timer[0] >= CANNON_MS) { relay_set(0, false); relay_timer[0] = 0; }
        if (relay_timer[3] && n - relay_timer[3] >= FIRE_IR_MS) { relay_set(3, false); relay_timer[3] = 0; relay_state[3] = false; }
        siren_update();
        pulse_pan = 544U + ((uint32_t)pan_angle * 1856U) / 180U;
        pulse_tilt = 544U + ((uint32_t)tilt_angle * 1856U) / 180U;
        pulse_half = buzzer_freq ? 500000U / buzzer_freq : 0;
        xSemaphoreGive(state_mutex);
        vTaskDelay(1); /* The SDK defaults to 100 Hz: pdMS_TO_TICKS(5) would busy-loop. */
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
    gpio_out(SERVO_PAN_PIN); gpio_out(SERVO_TILT_PIN); gpio_out(BUZZER_SIREN);
    ESP_ERROR_CHECK(hw_timer_init(pulse_isr, NULL));
    ESP_ERROR_CHECK(hw_timer_alarm_us(100, false));
}

void app_main(void) {
    state_mutex = xSemaphoreCreateMutex();
    ESP_ERROR_CHECK(state_mutex ? ESP_OK : ESP_ERR_NO_MEM);
    hardware_init();
    session_serial = esp_random();
    esp_err_t nvs_result = nvs_flash_init();
    if (nvs_result == ESP_ERR_NVS_NO_FREE_PAGES) {
        ESP_ERROR_CHECK(nvs_flash_erase());
        nvs_result = nvs_flash_init();
    }
    ESP_ERROR_CHECK(nvs_result);
    ESP_ERROR_CHECK(nvs_open("ecobot", NVS_READWRITE, &nvs_cfg));
    storage_load();
    verify_web_content();

    tcpip_adapter_init();
    ESP_ERROR_CHECK(esp_event_loop_init(wifi_event, NULL));
    wifi_init_with_ssid();
    wifi_start_ap();

    ESP_ERROR_CHECK(xTaskCreate(dns_task, "dns", 3072, NULL, 4, NULL) == pdPASS ? ESP_OK : ESP_ERR_NO_MEM);
    http_start();
    ESP_ERROR_CHECK(xTaskCreate(app_loop_task, "ecobot_loop", 4096, NULL, 5, NULL) == pdPASS ? ESP_OK : ESP_ERR_NO_MEM);

    if (CONFIG_ECOBOT_DEBUG_SERIAL) printf("[%s] ready SSID=%s URL=http://192.168.4.1/\n", LOG_TAG, ap_ssid);
}
