#include "theme.h"
#include "state.h"

// The palette is fixed: green, white and black, plus a strong red for the
// checker. The presets only move the three colors between the field, the
// weather block and the steps panel (3! = 6 arrangements). Text takes black
// on green / white and white on black; small labels and the ruler use the
// matching grey.
#define C(x) {GColor##x##ARGB8}
#define ON_LIGHT C(Black), C(DarkGray)
#define ON_DARK C(White), C(LightGray)
#define GREEN_BLK C(Green), C(Black)  // (color only)
#define WHITE_BLK C(White), C(Black)
#define BLACK_BLK C(Black), C(White)
#define RED C(Red), RULE_NONE

#if defined(PBL_COLOR)
// field, fg, muted, block, block_ink, panel, panel_ink, accent
static const Theme s_themes[THEME_COUNT] = {
  { C(Green), ON_LIGHT, BLACK_BLK, WHITE_BLK, RED },  // 0 green field, black block, white panel
  { C(Green), ON_LIGHT, WHITE_BLK, BLACK_BLK, RED },  // 1 green field, white block, black panel
  { C(White), ON_LIGHT, BLACK_BLK, GREEN_BLK, RED },  // 2 white field, black block, green panel
  { C(White), ON_LIGHT, GREEN_BLK, BLACK_BLK, RED },  // 3 white field, green block, black panel
  { C(Black), ON_DARK, GREEN_BLK, WHITE_BLK, RED },   // 4 black field, green block, white panel
  { C(Black), ON_DARK, WHITE_BLK, GREEN_BLK, RED },   // 5 black field, white block, green panel
};
#else
// Black & white (Pebble 2 / 2 Duo): no grey, so labels take the main ink and
// the checker is plain ink; a 1px rule stands in for the missing third color.
#define BW_LIGHT C(White), C(Black), C(Black)
#define BW_DARK C(Black), C(White), C(White)
static const Theme s_themes[THEME_COUNT] = {
  { BW_LIGHT, BLACK_BLK, WHITE_BLK, C(Black), RULE_TOP },    // 0 A paper
  { BW_LIGHT, BLACK_BLK, BLACK_BLK, C(Black), RULE_SPLIT },  // 1 B paper solid
  { BW_DARK, WHITE_BLK, BLACK_BLK, C(White), RULE_TOP },     // 2 C ink
  { BW_DARK, WHITE_BLK, WHITE_BLK, C(White), RULE_SPLIT },   // 3 D ink solid
};
#endif

const Theme *theme_get(void) {
  return &s_themes[g_settings.theme < THEME_COUNT ? g_settings.theme : 0];
}
