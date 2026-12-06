#pragma once
#include "alicore/alicore.h"
#include <cstdint>
#include <string>
#include <vector>

// Experimental flat C3503 payload runner, not a complete ALi machine.
class Machine {
public:
    static constexpr uint32_t RAM_SIZE = 128u * 1024 * 1024;
    Machine(const uint8_t* image, size_t size, const uint8_t* flash_image = nullptr, size_t flash_size = 0);
    int run(uint64_t budget);
    bool using_boot_rom() const { return boot_rom; }
    uint32_t pc() const { return core.pc; }
    int error() const { return core.last_error(); }
    uint64_t fault_address() const { return core.fault_addr; }
    uint64_t instructions() const { return core.icount; }
    std::string take_uart();
    std::vector<uint32_t> capture() const;
private:
    std::vector<uint8_t> ram, mmio, flash, boot_sram;
    bool boot_rom = false;
    ali::Core core;
    std::string uart;
    bool reboot_requested = false;
    static uint64_t device(void*, int, uint32_t, uint32_t, uint64_t);
    uint32_t read32(const std::vector<uint8_t>&, size_t) const;
};
