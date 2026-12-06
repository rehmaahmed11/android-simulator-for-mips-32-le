#pragma once
#include "alicore/alicore.h"
#include <cstdint>
#include <string>
#include <vector>

// Experimental flat C3503 payload runner, not a complete ALi machine.
class Machine {
public:
    static constexpr uint32_t RAM_SIZE = 32u * 1024 * 1024;
    Machine(const uint8_t* image, size_t size);
    int run(uint64_t budget);
    uint32_t pc() const { return core.pc; }
    uint64_t instructions() const { return core.icount; }
    std::string take_uart();
    std::vector<uint32_t> capture() const;
private:
    std::vector<uint8_t> ram, mmio;
    ali::Core core;
    std::string uart;
    static uint64_t device(void*, int, uint32_t, uint32_t, uint64_t);
    uint32_t read32(const std::vector<uint8_t>&, size_t) const;
};
