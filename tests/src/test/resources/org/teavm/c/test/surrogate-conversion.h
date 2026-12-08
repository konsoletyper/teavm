#include <stdint.h>

int32_t useUtf8Locale(void);
int32_t checkSurrogateEncoding(void);
int32_t checkInvalidSurrogateEncoding(void);
int32_t checkSurrogateDecoding(void);
int32_t checkTruncatedSurrogateDecoding(void);
int32_t checkInvalidSurrogateDecoding(void);
