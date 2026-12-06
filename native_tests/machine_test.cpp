#include "machine.h"
#include <cassert>
#include <cstdio>
int main() {
    // lui t0,0xb801; ori t0,t0,0x8300; addiu t1,zero,'A'; sb t1,0(t0); loop
    const uint8_t code[]={0x01,0xb8,0x08,0x3c, 0x00,0x83,0x08,0x35, 0x41,0x00,0x09,0x24,
                          0x00,0x00,0x09,0xa1, 0xff,0xff,0x00,0x10, 0,0,0,0};
    Machine m(code,sizeof(code));
    m.run(100);
    assert(m.take_uart()=="A");
    assert(m.instructions()>=100);
    assert(m.capture().size()==720*576);
    // Set GMA control/head, with a 720x576 ARGB1555 region preloaded into RAM.
    std::vector<uint8_t> image(0x2000 + 720*576*2, 0);
    auto word = [&](size_t at, uint32_t v) { for (int i=0;i<4;i++) image.at(at+i) = v >> (8*i); };
    // guest addresses = image offset + 0x200
    word(0,0x3c08b800); word(4,0x35086300); word(8,0x24090001); word(12,0xad090000);
    word(16,0x24091200); word(20,0xad090004); word(24,0x1000ffff); word(28,0);
    word(0x1000,0xaa000051); word(0x1000+20,1440u<<16 | 15); word(0x1000+28,0x2200);
    image[0x2000] = 0x00; image[0x2001] = 0xfc; // opaque red
    Machine display(image.data(),image.size());
    assert(display.run(100) == 0);
    assert(display.capture()[0] == 0xffff0000u);
    // A flash load at AFC00000 reaches the image's first word.
    const uint8_t flashCode[]={0xc0,0xaf,0x08,0x3c, 0x00,0x00,0x09,0x8d, 0x01,0xb8,0x0a,0x3c,
                               0x00,0x83,0x4a,0x35, 0x00,0x00,0x49,0xa1, 0xff,0xff,0x00,0x10, 0,0,0,0};
    const uint8_t flashImage[]={'F',0,0,0};
    Machine flashTest(flashCode,sizeof(flashCode),flashImage,sizeof(flashImage));
    assert(flashTest.run(100)==0);
    assert(flashTest.take_uart()=="F");
    // A watchdog reset request is surfaced rather than spinning forever.
    const uint8_t rebootCode[]={0x01,0xb8,0x08,0x3c, 0x00,0x85,0x08,0x35,
                                0x00,0xf0,0x09,0x24, 0x00,0x00,0x09,0xad,
                                0x67,0x00,0x09,0x24, 0x04,0x00,0x09,0xa1,
                                0xff,0xff,0x00,0x10, 0,0,0,0};
    Machine reboot(rebootCode,sizeof(rebootCode));
    assert(reboot.run(100)==8);
    // A C3503-style bootloader starts from copied boot SRAM, not flat maincode.
    std::vector<uint8_t> bootImage(0x1000,0xff);
    auto bootword = [&](size_t at, uint32_t v) { for (int i=0;i<4;i++) bootImage.at(at+i) = v >> (8*i); };
    bootword(0x800,0); bootword(0x804,0x3c089fe0); // nop; lui t0, 9fe0
    bootword(0x808,0x3c09b801); bootword(0x80c,0x35298300); // UART address
    bootword(0x810,0x240a0042); bootword(0x814,0xa12a0000); // send B
    bootword(0x818,0x1000ffff); bootword(0x81c,0);
    Machine boot(flashCode,sizeof(flashCode),bootImage.data(),bootImage.size());
    assert(boot.using_boot_rom());
    assert(boot.pc()==0x9fe00800);
    assert(boot.run(100)==0);
    assert(boot.take_uart()=="B");
    // Chip's ready bits persist across guest writes, including word reads.
    const uint8_t readyCode[]={0x00,0xb8,0x08,0x3c, 0x00,0x03,0x08,0x35,
        0x00,0x00,0x00,0xad, 0x00,0x00,0x09,0x8d, 0x00,0x01,0x29,0x31,
        0x01,0xb8,0x0a,0x3c, 0x00,0x83,0x4a,0x35, 0x02,0x4a,0x09,0x00,
        0x00,0x00,0x49,0xa1, 0xff,0xff,0x00,0x10, 0,0,0,0};
    Machine ready(readyCode,sizeof(readyCode));
    assert(ready.run(100)==0 && ready.take_uart()==std::string(1,'\1'));
    // SF_INS 0x9f switches flash reads to the JEDEC identification response.
    const uint8_t idCode[]={0x00,0xb8,0x08,0x3c, 0x98,0x00,0x08,0x35,
        0x9f,0x00,0x09,0x24, 0x00,0x00,0x09,0xa1,
        0xc0,0xaf,0x08,0x3c, 0x00,0x00,0x09,0x91,
        0x01,0xb8,0x0a,0x3c, 0x00,0x83,0x4a,0x35, 0x00,0x00,0x49,0xa1,
        0xff,0xff,0x00,0x10, 0,0,0,0};
    Machine id(idCode,sizeof(idCode));
    assert(id.run(100)==0 && id.take_uart()==std::string(1,static_cast<char>(0xef)));
    std::puts("MIPS, UART, display, flash, JEDEC, ready bits, watchdog and boot-ROM tests passed");
}
