#include <stdbool.h>
#include <stddef.h>
#include <stdint.h>

typedef struct {
    float time, typed, clicked, scrolled, cursor_x, cursor_y;
    uint32_t coat;
    uint16_t scan, flags;
} Frame;

uint32_t cat_coat_count(void);
size_t cat_coat_name(uint32_t coat, uint32_t language, uint8_t *output, size_t capacity);
bool cat_render(Frame frame, uint32_t side, uint8_t *output, size_t capacity);
int32_t cat_radio_button(float x, float y);
