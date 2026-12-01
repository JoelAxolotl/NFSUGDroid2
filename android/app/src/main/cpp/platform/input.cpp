#include "platform/input.h"

#include <cmath>
#include <cstring>
#include <deque>
#include <mutex>
#include <utility>

#include "core/log.h"

namespace input {

namespace {
std::mutex g_mu;
Pad g_pads[2];
uint8_t g_keys[256];        // physical keyboard (DIK layout)
uint8_t g_game_state[256];  // last game-visible keyboard, for transition events
std::deque<KeyEvent> g_events;  // bounded log of transitions
uint64_t g_next_seq = 1;

bool g_driving = false;     // active keyboard action map (set_driving)
uint32_t g_held = 0;        // controls() at the last update
uint32_t g_held_drive = 0;  // of g_held: pressed while the driving map was active

// Analog inputs used as digital controls, above the Xbox button bits.
constexpr uint32_t kLTrig = 1u << 20, kRTrig = 1u << 21, kLsUp = 1u << 22, kLsDown = 1u << 23, kRsUp = 1u << 24,
                   kRsDown = 1u << 25;

float pick(float a, float b) { return std::fabs(a) >= std::fabs(b) ? a : b; }

Pad merged_locked() {
    const Pad& a = g_pads[0];
    const Pad& b = g_pads[1];
    Pad m;
    m.buttons = a.buttons | b.buttons;
    m.lx = pick(a.lx, b.lx);
    m.ly = pick(a.ly, b.ly);
    m.rx = pick(a.rx, b.rx);
    m.ry = pick(a.ry, b.ry);
    m.lt = std::fmax(a.lt, b.lt);
    m.rt = std::fmax(a.rt, b.rt);
    return m;
}

// The pad's buttons plus its analog inputs as digital controls.
uint32_t controls(const Pad& p) {
    uint32_t c = p.buttons & 0xFFFFu;
    if (p.lt > 0.3f) c |= kLTrig;
    if (p.rt > 0.3f) c |= kRTrig;
    if (p.ly < -0.5f) c |= kLsUp;
    if (p.ly > 0.5f) c |= kLsDown;
    if (p.ry < -0.5f) c |= kRsUp;
    if (p.ry > 0.5f) c |= kRsDown;
    return c;
}

// Xbox pad -> NFSU2's own default keyboard bindings (the DIKEYBOARD_* semantics
// of the action maps in SPEED2.EXE), with the console layout:
//
//   control   driving (map with Throttle)        menus (front-end maps)
//   RT / LT   throttle Up+W / brake Down+S       Menu Button 3 '.' / Button 2 ','
//   LS        steer Left/Right                   navigate (arrows)
//   D-pad     Engage Enter, World map M,         navigate (arrows)
//             Legend T, SMS Tab (up/left/down/right)
//   A / B     handbrake Space / nitrous LAlt     select Enter / back Esc
//   X / Y     look back B / camera C             customise C / preset P
//   RB / LB   shift up LShift / down LCtrl       Menu R1 ']' / L1 '['
//   RS y      shift up / down                    zoom in Home / out End
//   Start     pause Esc                          back Esc
//   Back      respot R                           quit Q
//   LS / RS   hydraulics H / J                   race options R / help H
//
// Throttle and brake also press W/S because the driving map marks Up/Down
// DIA_APPNOMAP for them. The left stick's Y axis never touches the throttle.
// A control keeps the context it was pressed in until released, so a held
// button never turns into a menu action when the game changes maps.
void game_keys_locked(uint8_t keys[256]) {
    memcpy(keys, g_keys, 256);
    const Pad p = merged_locked();
    const uint32_t drv = g_held & g_held_drive, fe = g_held & ~g_held_drive;
    auto press = [&](int dik, bool on) {
        if (on) keys[dik] = 0x80;
    };
    press(0xCB, p.lx < -0.35f || (fe & kDpadLeft));
    press(0xCD, p.lx > 0.35f || (fe & kDpadRight));
    press(0xC8, (drv & kRTrig) || (fe & (kDpadUp | kLsUp)));
    press(0xD0, (drv & kLTrig) || (fe & (kDpadDown | kLsDown)));
    // driving
    press(0x11, drv & kRTrig);
    press(0x1F, drv & kLTrig);
    press(0x39, drv & kA);
    press(0x38, drv & kB);
    press(0x30, drv & kX);
    press(0x2E, (drv & kY) || (fe & kX));
    press(0x2A, drv & (kRB | kRsUp));
    press(0x1D, drv & (kLB | kRsDown));
    press(0x01, (drv & kStart) || (fe & (kB | kStart)));
    press(0x13, (drv & kBack) || (fe & kLThumb));
    press(0x1C, (drv & kDpadUp) || (fe & kA));
    press(0x32, drv & kDpadLeft);
    press(0x14, drv & kDpadDown);
    press(0x0F, drv & kDpadRight);
    press(0x23, (drv & kLThumb) || (fe & kRThumb));
    press(0x24, drv & kRThumb);
    // menus
    press(0x19, fe & kY);
    press(0x1A, fe & kLB);
    press(0x1B, fe & kRB);
    press(0x33, fe & kLTrig);
    press(0x34, fe & kRTrig);
    press(0x10, fe & kBack);
    press(0xC7, fe & kRsUp);
    press(0xCF, fe & kRsDown);
}

// Records transitions of the game-visible keyboard. Called with g_mu held.
void update_events_locked() {
    const uint32_t now_held = controls(merged_locked());
    const uint32_t pressed = now_held & ~g_held;
    g_held_drive = g_driving ? (g_held_drive | pressed) : (g_held_drive & ~pressed);
    g_held_drive &= now_held;
    g_held = now_held;
    uint8_t now[256];
    game_keys_locked(now);
    for (int k = 1; k < 256; ++k) {
        if ((now[k] & 0x80) == (g_game_state[k] & 0x80)) continue;
        g_game_state[k] = now[k];
        g_events.push_back(KeyEvent{g_next_seq++, (uint8_t)k, (now[k] & 0x80) != 0});
        if (g_events.size() > 512) g_events.pop_front();
    }
}
}  // namespace

void set_pad(int source, const Pad& p) {
    if (source < 0 || source > 1) return;
    uint32_t before;
    {
        std::lock_guard<std::mutex> lk(g_mu);
        before = g_pads[source].buttons;
        g_pads[source] = p;
        update_events_locked();
    }
    if (p.buttons != before)
        LOGI("input: %s buttons %05x", source == kSourceTouch ? "touch" : "controller", p.buttons);
}

Pad merged() {
    std::lock_guard<std::mutex> lk(g_mu);
    return merged_locked();
}

void set_key(int dik, bool down) {
    if (dik <= 0 || dik > 255) return;
    std::lock_guard<std::mutex> lk(g_mu);
    g_keys[dik] = down ? 0x80 : 0;
    update_events_locked();
}

void set_driving(bool d) {
    {
        std::lock_guard<std::mutex> lk(g_mu);
        if (g_driving == d) return;
        g_driving = d;
        update_events_locked();
    }
    LOGI("input: %s controls", d ? "driving" : "menu");
}

bool driving() {
    std::lock_guard<std::mutex> lk(g_mu);
    return g_driving;
}

void keyboard(uint8_t out[256]) {
    std::lock_guard<std::mutex> lk(g_mu);
    memcpy(out, g_keys, 256);
}

void game_keys(uint8_t keys[256]) {
    std::lock_guard<std::mutex> lk(g_mu);
    game_keys_locked(keys);
}

bool next_key_event(uint64_t* cursor, KeyEvent* out) {
    std::lock_guard<std::mutex> lk(g_mu);
    if (*cursor == 0) *cursor = g_next_seq;  // new consumer: only future events
    for (const KeyEvent& e : g_events) {
        if (e.seq >= *cursor) {
            *out = e;
            *cursor = e.seq + 1;
            return true;
        }
    }
    return false;
}

uint32_t dik_to_vk(int dik) {
    static const uint8_t kLetters[26] = {0x1E, 0x30, 0x2E, 0x20, 0x12, 0x21, 0x22, 0x23, 0x17, 0x24, 0x25, 0x26, 0x32,
                                         0x31, 0x18, 0x19, 0x10, 0x13, 0x1F, 0x14, 0x16, 0x2F, 0x11, 0x2D, 0x15, 0x2C};
    for (int i = 0; i < 26; ++i)
        if (kLetters[i] == dik) return 'A' + (uint32_t)i;
    if (dik >= 0x02 && dik <= 0x0A) return '1' + (uint32_t)(dik - 0x02);
    if (dik == 0x0B) return '0';
    if (dik >= 0x3B && dik <= 0x44) return 0x70 + (uint32_t)(dik - 0x3B);  // F1-F10
    switch (dik) {
        case 0x01: return 0x1B;  // Escape
        case 0x0E: return 0x08;  // Backspace
        case 0x0F: return 0x09;  // Tab
        case 0x1C: return 0x0D;  // Enter
        case 0x1D: case 0x9D: return 0x11;  // Ctrl
        case 0x2A: case 0x36: return 0x10;  // Shift
        case 0x38: case 0xB8: return 0x12;  // Alt
        case 0x39: return 0x20;  // Space
        case 0x57: return 0x7A;  // F11
        case 0x58: return 0x7B;  // F12
        case 0xC7: return 0x24;  // Home
        case 0xC8: return 0x26;  // Up
        case 0xC9: return 0x21;  // PgUp
        case 0xCB: return 0x25;  // Left
        case 0xCD: return 0x27;  // Right
        case 0xCF: return 0x23;  // End
        case 0xD0: return 0x28;  // Down
        case 0xD1: return 0x22;  // PgDn
        case 0xD2: return 0x2D;  // Insert
        case 0xD3: return 0x2E;  // Delete
        default: return 0;
    }
}

}  // namespace input
