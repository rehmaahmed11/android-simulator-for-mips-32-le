#include "machine.h"
#include <algorithm>
#include <cstring>
#include <stdexcept>

static size_t flash_capacity(size_t size) {
    if (size > 0x1000000) throw std::runtime_error("Flash image exceeds 16 MiB");
    size_t capacity = 0x400000;
    while (capacity < size) capacity *= 2;
    return capacity;
}
Machine::Machine(const uint8_t* image, size_t size, const uint8_t* flash_image, size_t flash_size)
    : ram(RAM_SIZE), mmio(0x1000000), flash(flash_capacity(flash_size), 0xff) {
    if (!image || size == 0 || size > RAM_SIZE - 0x200) throw std::runtime_error("Invalid flat firmware size");
    if (flash_image && flash_size) std::memcpy(flash.data(), flash_image, std::min(flash.size(), flash_size));
    // C3503 boot ROM copies the first 0x60000 bytes to on-chip SRAM.
    if (flash_size >= 0x810 && read32(flash, 0x800) == 0) {
        for (size_t p=0x804; p<=0x80c; p+=4) {
            uint32_t w=read32(flash,p), imm=w&0xffff;
            if ((w >> 26) == 0x0f && (imm==0x9fe0 || imm==0x9fe1 || imm==0xbfe0)) boot_rom=true;
        }
    }
    if (boot_rom) {
        boot_sram.resize(0x100000);
        std::copy_n(flash.begin(), 0x60000, boot_sram.begin());
    } else {
        std::memcpy(ram.data() + 0x200, image, size);
    }
    for (uint32_t base : {0u, 0x80000000u, 0xa0000000u})
        if (core.map_ptr(base, RAM_SIZE, 7, ram.data())) throw std::runtime_error("RAM mapping failed");
    // Flash windows, with ALi's backwards 4 MiB segment order. Private copy;
    // guest writes cannot modify the file selected through the picker.
    for (uint32_t phys : {0x0f000000u, 0x1f000000u})
        for (uint32_t seg : {0u, 0x80000000u, 0xa0000000u})
            for (uint32_t offset = 0; offset < 0x1000000; offset += 0x100000) {
                size_t index = (((0xc00000 - (offset & 0xc00000)) & 0xffffff) | (offset & 0x3fffff)) % flash.size();
                uint8_t* ptr = boot_rom && phys == 0x1f000000u && offset == 0xe00000 ? boot_sram.data() : flash.data() + index;
                const bool sram = boot_rom && phys == 0x1f000000u && offset == 0xe00000;
                const uint32_t perms = (seg == 0 && !sram) ? 5 : 7;
                if (core.map_ptr(seg + phys + offset, 0x100000, perms, ptr))
                    throw std::runtime_error("Flash or boot SRAM mapping failed");
            }
    for (uint32_t base : {0x98000000u, 0xb8000000u})
        if (core.map_ptr(base, mmio.size(), 7, mmio.data())) throw std::runtime_error("MMIO mapping failed");
    core.set_device_window(0x18000000, mmio.data(), mmio.size(), device, this);
    const uint32_t windows[] = {0x0f000000, 0x1f000000};
    core.set_flash_cmd(false, windows, 2);
    core.spi.jedec[2] = static_cast<uint8_t>(__builtin_ctz(static_cast<unsigned>(flash.size())));
    core.spi_config(true, flash.data(), nullptr, flash.size());
    core.set_dev_flags(0x98, 4, ali::Core::DF_NATIVE);
    core.set_dev_flags(0x2e098, 4, ali::Core::DF_NATIVE);
    // Minimal fixed C3503 identity and UART. Most devices remain plain memory.
    mmio[2] = 0x03; mmio[3] = 0x35; mmio[1] = 0xc0;
    mmio[0x302] = 0x80; mmio[0x18305] = 0x60;
    mmio[0x98] = mmio[0x2e098] = 0x03; mmio[0x99] = mmio[0x2e099] = 0x0d;
    core.set_dev_flags(0x300, 4, ali::Core::DF_READ);
    core.set_dev_flags(0x18300, 1, ali::Core::DF_WRITE);
    core.set_dev_flags(0x18504, 1, ali::Core::DF_WRITE);
    // DDR-training answers used by the C3503 bootloader.
    const uint32_t lane0[] = {0x0ff00ff0,0xff00ff00,0x00ff00ff,0xf00ff00f,0x0ff00ff0,0x00ff00ff,0xff00ff00,0x0ff00ff0};
    const uint32_t other[] = {0xa55aa55a,0xff00ff00,0x00ff00ff,0x5aa55aa5,0xa55aa55a,0x00ff00ff,0xff00ff00,0xa55aa55a};
    auto write_word = [&](size_t off, uint32_t v) { for (int i=0;i<4;++i) mmio[off+i]=v>>(8*i); };
    write_word(0x3e08c,0xc0000040);
    for (unsigned lane=0;lane<4;lane++) for (unsigned i=0;i<8;i++)
        write_word(0x3e090+lane*0x20+i*4, lane ? other[i] : lane0[i]);
    core.reg_write(ali::REG_PC, boot_rom ? 0x9fe00800 : 0x80000200);
    core.reg_write(ali::REG_GPR0 + 29, boot_rom ? 0x9fe07f00 : 0x81bfffe0);
}
uint64_t Machine::device(void* ctx, int write, uint32_t off, uint32_t size, uint64_t value) {
    auto* self = static_cast<Machine*>(ctx);
    if (write) {
        if (off == 0x18300 && size == 1 && !(self->mmio[0x18303] & 0x80)) {
            if (self->uart.size() < 65536) self->uart.push_back(static_cast<char>(value));
        }
        if (off == 0x18504 && (value & 0x64) == 0x64 && self->read32(self->mmio, 0x18500) >= 0xffff0000u) self->reboot_requested = true;
        for (uint32_t i=0; i<size && off+i<self->mmio.size(); ++i) self->mmio[off+i] = value >> (i*8);
        return value;
    }
    // C3503 ready bits: reads must reassert them even after guest writes.
    for (uint32_t i=0; i<size && off+i<self->mmio.size(); ++i) {
        if (off+i == 0x301) self->mmio[off+i] |= 0x01;
        if (off+i == 0x302) self->mmio[off+i] |= 0x80;
    }
    uint64_t result=0;
    for (uint32_t i=0; i<size && off+i<self->mmio.size(); ++i) result |= uint64_t(self->mmio[off+i]) << (i*8);
    return result;
}
int Machine::run(uint64_t budget) {
    if (reboot_requested) return 8;
    int reason = core.run(core.icount + budget);
    if (reboot_requested) return 8;
    return reason == ali::STOP_COUNT ? 0 : reason;
}
std::string Machine::take_uart() { std::string s; s.swap(uart); return s; }
uint32_t Machine::read32(const std::vector<uint8_t>& b, size_t o) const {
    if (o > b.size() || b.size()-o < 4) return 0;
    return uint32_t(b[o]) | uint32_t(b[o+1])<<8 | uint32_t(b[o+2])<<16 | uint32_t(b[o+3])<<24;
}
std::vector<uint32_t> Machine::capture() const {
    // Native 720x576 ARGB1555 GMA layer 0 only. Bound every guest-controlled address.
    constexpr unsigned W=720, H=576;
    std::vector<uint32_t> pixels(W*H, 0xff000000);
    if (!(read32(mmio, 0x6300)&1)) return pixels;
    uint32_t head=read32(mmio, 0x6304)&0x1fffffff;
    if (head > ram.size() || ram.size()-head < 32) return pixels;
    uint32_t cfg=read32(ram,head), pitch=read32(ram,head+20)>>16 & 0x3fff;
    uint32_t bitmap=read32(ram,head+28)&0x1fffffff;
    if (!(cfg&1) || ((cfg>>4)&15)!=5 || pitch < W*2) return pixels;
    if (uint64_t(bitmap)+uint64_t(H-1)*pitch+W*2 > ram.size()) return pixels;
    for (unsigned y=0;y<H;++y) for (unsigned x=0;x<W;++x) {
        size_t off=bitmap+y*pitch+x*2;
        uint16_t c=uint16_t(ram[off])|uint16_t(ram[off+1])<<8;
        if (!(c&0x8000)) continue;
        unsigned r=(c>>10)&31,g=(c>>5)&31,b=c&31;
        pixels[y*W+x]=0xff000000u | ((r<<3|r>>2)<<16) | ((g<<3|g>>2)<<8) | (b<<3|b>>2);
    }
    return pixels;
}
