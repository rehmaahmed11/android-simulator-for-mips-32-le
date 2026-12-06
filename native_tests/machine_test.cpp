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
    std::puts("MIPS execution, UART and ARGB1555 capture smoke tests passed");
}
