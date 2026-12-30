// ARM64 helper: ptrace POKETEXT (which makes the kernel flush i-cache) at an
// ELF-relative offset in the running vendor vibrator service.  Writes a whole
// aligned 8-byte word because POKETEXT uses sizeof(long).
// Usage: poke_text <pid> <elf-offset-hex> <new-32bit-word-hex>
#define _GNU_SOURCE
#include <errno.h>
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <sys/ptrace.h>
#include <sys/types.h>
#include <sys/wait.h>
#include <unistd.h>

int main(int argc, char **argv) {
    if (argc != 4) { fprintf(stderr, "usage: %s pid off_hex newword_hex\n", argv[0]); return 2; }
    pid_t pid = (pid_t)atoi(argv[1]);
    unsigned long off = strtoul(argv[2], NULL, 16);
    uint32_t newword = (uint32_t)strtoul(argv[3], NULL, 16);

    char path[64];
    snprintf(path, sizeof(path), "/proc/%d/maps", pid);
    FILE *f = fopen(path, "r");
    if (!f) { perror("maps"); return 3; }
    unsigned long base = 0; char line[1024];
    while (fgets(line, sizeof(line), f)) {
        if (strstr(line, "vendor.vivo.hardware.vibrator.custom.service") && strstr(line, "00000000")) {
            base = strtoul(line, NULL, 16); break;
        }
    }
    fclose(f);
    if (!base) { fprintf(stderr, "base not found\n"); return 4; }
    unsigned long addr = (base + off) & ~7UL; // aligned 8-byte word
    int high = (int)(((base + off) & 4UL) != 0);

    if (ptrace(PTRACE_ATTACH, pid, NULL, NULL) != 0) { perror("PTRACE_ATTACH"); return 5; }
    int st = 0; waitpid(pid, &st, 0);
    errno = 0;
    long old = ptrace(PTRACE_PEEKTEXT, pid, (void *)addr, NULL);
    if (old == -1 && errno) { perror("PEEKTEXT"); ptrace(PTRACE_DETACH, pid, NULL, NULL); return 6; }
    uint64_t v = (uint64_t)(unsigned long)old;
    uint32_t old32 = high ? (uint32_t)(v >> 32) : (uint32_t)v;
    printf("pid=%d base=%lx addr=%lx %s old=%08x new=%08x\n", pid, base, addr,
           high ? "high" : "low", old32, newword);
    if (high) v = (v & 0xffffffffULL) | ((uint64_t)newword << 32);
    else      v = (v & 0xffffffff00000000ULL) | (uint64_t)newword;
    if (ptrace(PTRACE_POKETEXT, pid, (void *)addr, (void *)(unsigned long)v) != 0) {
        perror("POKETEXT"); ptrace(PTRACE_DETACH, pid, NULL, NULL); return 7;
    }
    errno = 0;
    long chk = ptrace(PTRACE_PEEKTEXT, pid, (void *)addr, NULL);
    if (chk == -1 && errno) perror("PEEK check");
    uint32_t chk32 = high ? (uint32_t)((uint64_t)(unsigned long)chk >> 32)
                          : (uint32_t)(uint64_t)(unsigned long)chk;
    printf("readback=%08x\n", chk32);
    ptrace(PTRACE_DETACH, pid, NULL, NULL);
    return chk32 == newword ? 0 : 8;
}
