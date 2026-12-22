"""Build a minimal Linux/Android AArch64 radio-power helper using syscalls.
No vendor binary is copied. ioctl numbers verified from FT101 driver bridge.
"""
import sys,struct
from pathlib import Path
sys.path.insert(0,str(Path(__file__).parent/'pylibs'))
from keystone import Ks,KS_ARCH_ARM64,KS_MODE_LITTLE_ENDIAN
code='''
 adr x1, device
 mov x0, #-100
 mov x2, #2
 movk x2, #8, lsl #16
 mov x3, #0
 mov x8, #56
 svc #0
 tbnz x0, #63, fail
 mov x19, x0
 adr x2, value
 mov x1, #0x4807
 movk x1, #0x4004, lsl #16
 mov x8, #29
 svc #0
 tbnz x0, #63, fail
 mov x0, x19
 adr x2, value
 mov x1, #0x4808
 movk x1, #0x4004, lsl #16
 mov x8, #29
 svc #0
 tbnz x0, #63, fail
 mov x0, x19
 mov x8, #57
 svc #0
 mov x0, #0
 b done
fail:
 mov x0, #1
done:
 mov x8, #93
 svc #0
device:
 .ascii "/dev/iodev"
 .byte 0
 .balign 4
value:
 .word 1
'''
ks=Ks(KS_ARCH_ARM64,KS_MODE_LITTLE_ENDIAN);data=bytes(ks.asm(code,addr=0x400100)[0]);size=0x100+len(data)
eh=struct.pack('<16sHHIQQQIHHHHHH',b'\x7fELF\x02\x01\x01'+b'\0'*9,2,183,1,0x400100,64,0,0,64,56,1,0,0,0)
ph=struct.pack('<IIQQQQQQ',1,5,0,0x400000,0x400000,size,size,0x1000)
out=Path(__file__).parents[1]/'ft101-app/assets/radio-power';out.write_bytes(eh+ph+b'\0'*(0x100-len(eh)-len(ph))+data);print('radio-power',size)
