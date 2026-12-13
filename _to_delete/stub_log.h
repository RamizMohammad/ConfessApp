#pragma once
#include <cstdio>
enum { ANDROID_LOG_INFO = 4, ANDROID_LOG_ERROR = 6 };
#define __android_log_print(p, tag, ...) (std::fprintf(stderr, __VA_ARGS__), 0)
