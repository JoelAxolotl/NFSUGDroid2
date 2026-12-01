#pragma once
// Host input state, written by the Java side (touch overlay, controllers,
// keyboards) and read by the DirectInput8 implementation.
#include <cstdint>

namespace input {

// Xbox controller buttons (XInput bit layout), from the touch overlay or a physical pad.
enum Button : uint32_t {
    kDpadUp = 0x0001, kDpadDown = 0x0002, kDpadLeft = 0x0004, kDpadRight = 0x0008,
    kStart = 0x0010, kBack = 0x0020, kLThumb = 0x0040, kRThumb = 0x0080,
    kLB = 0x0100, kRB = 0x0200, kA = 0x1000, kB = 0x2000, kX = 0x4000, kY = 0x8000,
};

struct Pad {
    uint32_t buttons = 0;
    float lx = 0, ly = 0, rx = 0, ry = 0;  // [-1, 1], +y down
    float lt = 0, rt = 0;                  // [0, 1]
};

constexpr int kSourceTouch = 0;
constexpr int kSourceController = 1;

void set_pad(int source, const Pad& p);
// Touch and controller merged: buttons OR-ed, axes by larger magnitude.
Pad merged();

void set_key(int dik, bool down);
void keyboard(uint8_t out[256]);  // DirectInput layout: 0x80 = pressed

// Keyboard as the game sees it: physical keys plus the Xbox pad mirrored onto
// NFSU2's default keyboard bindings for the active context (see input.cpp).
void game_keys(uint8_t out[256]);

// Which of the game's keyboard action maps is active: driving (it has the
// Throttle action) or a menu / front-end map. Set by DirectInput SetActionMap.
void set_driving(bool driving);
bool driving();

// Windows virtual-key code for a DIK scan code (0 if unmapped).
uint32_t dik_to_vk(int dik);

// Key transitions of game_keys(), logged as they happen so that presses
// shorter than a consumer's polling interval are never lost. Each consumer
// (user32 message pump, DirectInput keyboard) keeps its own cursor; a cursor
// of 0 starts at the current end of the log.
struct KeyEvent {
    uint64_t seq;
    uint8_t dik;
    bool down;
};
bool next_key_event(uint64_t* cursor, KeyEvent* out);

}  // namespace input
