#pragma once
#include <pebble.h>

// Color roles, kept deliberately few: a field, two inks, two blocks and a
// single spot color.
typedef struct {
  GColor bg;         // the field
  GColor fg;         // main ink: time, date, marks
  GColor muted;      // secondary ink: ruler, small labels, empty battery cells
  GColor block;      // weather block
  GColor block_ink;
  GColor panel;      // steps panel
  GColor panel_ink;
  GColor accent;     // the one spot color (checker, shake overlay)
  uint8_t rule;      // black & white: line that keeps the steps panel apart (ThemeRule)
} Theme;

// On a two-color screen the steps panel can match the field (needs a line
// on top) or the weather block (needs a line between the two).
typedef enum { RULE_NONE = 0, RULE_TOP = 1, RULE_SPLIT = 2 } ThemeRule;

const Theme *theme_get(void);
