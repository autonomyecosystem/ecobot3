#include <assert.h>
#include <stdio.h>
#include <string.h>
#include "control.h"
#include "drive.h"
#include "pulse.h"
#include "query.h"
#include "dns.h"
#include "api.h"

static void sessions(void) {
    control_t c = {0};
    assert(!control_owner(&c, 1, 10));
    control_begin(&c, 1, 10, UINT32_MAX - 4000U);
    assert(control_owner(&c, 1, 10));
    assert(!control_owner(&c, 2, 10)); /* Another client on the same IP is distinct. */
    assert(!control_owner(&c, 1, 9));
    assert(!control_sequence(&c, 0));
    assert(control_sequence(&c, 99));
    assert(control_sequence(&c, 100)); /* STOP advances, never clears, the barrier. */
    assert(!control_sequence(&c, 99));
    assert(!control_sequence(&c, 100));
    assert(control_sequence(&c, 101));
    assert(!control_expired(&c, 1000, 8000));
    assert(control_expired(&c, 5000, 8000));
    control_end(&c);
    assert(!control_owner(&c, 1, 10));
    control_begin(&c, 1, 11, 0);
    assert(!control_owner(&c, 1, 10)); /* Reacquisition cannot replay the old session. */
    assert(control_sequence(&c, 65535));
    assert(control_sequence(&c, 1));
    assert(!control_sequence(&c, 65535));
}

static void drive(void) {
    drive_cfg_t cfg = {.pwm_min_move=35,.dead_zone=8,.expo_curve=1.8f,.turn_mix=.85f,
        .spin_band=0,.slew_rate=1100,.brake_zero=8};
    assert(ecobot_deadzone(&cfg, 0) == 0);
    assert(ecobot_deadzone(&cfg, 7) == 0);
    motor_out_t m = ecobot_arcade_mix(&cfg, 1, 0);
    assert(m.pwm_l == 255 && m.pwm_r == 255 && m.dir_l && m.dir_r);
    m = ecobot_arcade_mix(&cfg, 0, 1);
    assert(m.dir_l && !m.dir_r);
    m = ecobot_arcade_mix(&cfg, -.5f, 1);
    assert(!m.dir_l && !m.dir_r); /* Moving curves do not unexpectedly reverse one motor. */
    slew_state_t slew = {100,true,0};
    ecobot_slew_motor(&cfg, &slew, 100, false, 100, 20);
    assert(slew.dir && slew.current < 100); /* Brake before direction change. */
    for (unsigned t=120; t<400; t+=20) ecobot_slew_motor(&cfg, &slew, 100, false, t, 20);
    assert(!slew.dir && slew.current > 0);
}

static void decoding(void) {
    char out[33];
    assert(ecobot_decode("Robot%20di%20Giuseppe",out,sizeof(out)));
    assert(!strcmp(out,"Robot di Giuseppe"));
    assert(ecobot_decode("Nome+con+spazi",out,sizeof(out)));
    assert(!strcmp(out,"Nome con spazi"));
    assert(!ecobot_decode("%",out,sizeof(out)));
    assert(!ecobot_decode("%0",out,sizeof(out)));
    assert(!ecobot_decode("%00",out,sizeof(out)));
    assert(!ecobot_decode("%ZZ",out,sizeof(out)));
    assert(!ecobot_decode("abcd",out,4));
    assert(ecobot_decode("abc",out,4));
}

static void pulses(void) {
    pulse_t p = {0};
    uint32_t t=0, pan_start=0, tilt_start=0, frames=0, buzz_edges=0;
    while (t<1000000) {
        pulse_event_t e=pulse_step(&p, 1000, 2000, 500);
        if(e.set&PULSE_PAN){assert(t%20000==0);pan_start=t;frames++;}
        if(e.set&PULSE_TILT)tilt_start=t;
        if(e.clear&PULSE_PAN)assert(t-pan_start==1000);
        if(e.clear&PULSE_TILT)assert(t-tilt_start==2000);
        if((e.set|e.clear)&PULSE_BUZZ)buzz_edges++;
        assert(e.delay>=10 && e.delay<=20000);t+=e.delay;
    }
    assert(frames==50 && buzz_edges==2000);
    pulse_event_t off=pulse_step(&p,544,2400,0);
    assert(off.clear&PULSE_BUZZ);
}

static void dns(void) {
    uint8_t query[] = {0x12,0x34,1,0,0,1,0,0,0,0,0,0,5,'r','o','b','o','t',0,0,1,0,1};
    uint8_t buf[512];
    for (size_t n=0; n<sizeof(query); ++n) {
        memcpy(buf,query,sizeof(query));
        assert(!ecobot_dns_reply(buf,n,sizeof(buf))); /* Every truncated query is rejected. */
    }
    memcpy(buf,query,sizeof(query));
    size_t size=ecobot_dns_reply(buf,sizeof(query),sizeof(buf));
    assert(size==sizeof(query)+16 && buf[7]==1 && buf[size-4]==192 && buf[size-1]==1);
    memcpy(buf,query,sizeof(query));buf[20]=28;
    assert(ecobot_dns_reply(buf,sizeof(query),sizeof(buf))==sizeof(query) && buf[7]==0);
    memcpy(buf,query,sizeof(query));buf[12]=0xc0;buf[13]=12;
    assert(!ecobot_dns_reply(buf,sizeof(query),sizeof(buf))); /* Compression loops are rejected. */
    memcpy(buf,query,sizeof(query));buf[12]=63;
    assert(!ecobot_dns_reply(buf,sizeof(query),sizeof(buf)));
    memcpy(buf,query,sizeof(query));
    assert(!ecobot_dns_reply(buf,sizeof(query),sizeof(query)));
}

static void api(void) {
    assert(ecobot_name_ok("ECOBOT-3"));
    assert(ecobot_name_ok("Robot di Giuseppe_2.0"));
    assert(ecobot_name_ok("12345678901234567890123456789012"));
    assert(!ecobot_name_ok("123456789012345678901234567890123")); /* SSID limit: 32 bytes. */
    assert(!ecobot_name_ok(""));
    assert(!ecobot_name_ok("Robot\"x")); /* Would break the JSON in /getinfo and /getname. */
    assert(!ecobot_name_ok("Robot\\x"));
    assert(!ecobot_name_ok("Caff\xc3\xa8"));
    assert(ecobot_octet_stream("application/octet-stream"));
    assert(ecobot_octet_stream("Application/Octet-Stream"));
    assert(ecobot_octet_stream("application/octet-stream; charset=binary"));
    assert(ecobot_octet_stream("application/octet-stream;"));
    assert(!ecobot_octet_stream("application/octet-streamx"));
    assert(!ecobot_octet_stream("application/octet"));
    assert(!ecobot_octet_stream("multipart/form-data; boundary=x"));
    assert(!ecobot_octet_stream(""));
}

int main(void) {
    sessions();drive();decoding();pulses();dns();api();
    puts("PASS: sessions, STOP barrier, wraparound, drive, URL decoding, servo/buzzer timing, malformed DNS, API rules");
}
