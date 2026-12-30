// Tiny ARM64 helper used only during the KSU/HAL experiment:
// patches a 32-bit word in a running vendor HAL's PIE .text via /proc/<pid>/mem.
// Usage: mem_patch <pid> <vaddr-offset-hex> <new-word-hex> [attach]
// vaddr-offset is relative to the ELF base (value 0 for the first r--p mapping).
#define _GNU_SOURCE
#include <errno.h>
#include <fcntl.h>
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <sys/ptrace.h>
#include <sys/types.h>
#include <sys/wait.h>
#include <unistd.h>

int main(int argc, char **argv) {
    if (argc < 4) {
        fprintf(stderr, "usage: %s pid off_hex newword_hex [attach]\n", argv[0]);
        return 2;
    }
    pid_t pid = (pid_t)atoi(argv[1]);
    unsigned long off = strtoul(argv[2], NULL, 16);
    unsigned int newword = (unsigned int)strtoul(argv[3], NULL, 16);

    char maps_path[64];
    snprintf(maps_path, sizeof(maps_path), "/proc/%d/maps", pid);
    FILE *f = fopen(maps_path, "r");
    if (!f) { perror("fopen maps"); return 3; }
    unsigned long base = 0;
    char line[1024];
    while (fgets(line, sizeof(line), f)) {
        if (strstr(line, "vendor.vivo.hardware.vibrator.custom.service") &&
            strstr(line, "00000000")) {
            base = strtoul(line, NULL, 16);
            break;
        }
    }
    fclose(f);
    if (!base) { fprintf(stderr, "ELF base not found\n"); return 4; }
    unsigned long addr = base + off;

    int attach = (argc >= 5 && strcmp(argv[4], "attach") == 0);
    if (attach) {
        if (ptrace(PTRACE_ATTACH, pid, NULL, NULL) != 0) {
            perror("PTRACE_ATTACH");
            return 5;
        }
        int st = 0;
        waitpid(pid, &st, 0);
    }

    char mem_path[64];
    snprintf(mem_path, sizeof(mem_path), "/proc/%d/mem", pid);
    int fd = open(mem_path, O_RDWR);
    if (fd < 0) { perror("open mem"); if (attach) ptrace(PTRACE_DETACH, pid, NULL, NULL); return 6; }

    unsigned int old = 0;
    if (pread(fd, &old, sizeof(old), (off_t)addr) != (ssize_t)sizeof(old)) {
        perror("pread");
        close(fd);
        if (attach) ptrace(PTRACE_DETACH, pid, NULL, NULL);
        return 7;
    }
    printf("pid=%d base=%lx addr=%lx old=%08x new=%08x\n", pid, base, addr, old, newword);
    if (old == newword) { close(fd); if (attach) ptrace(PTRACE_DETACH, pid, NULL, NULL); return 0; }

    ssize_t n = pwrite(fd, &newword, sizeof(newword), (off_t)addr);
    if (n != (ssize_t)sizeof(newword)) {
        perror("pwrite");
        close(fd);
        if (attach) ptrace(PTRACE_DETACH, pid, NULL, NULL);
        return 8;
    }
    unsigned int chk = 0;
    pread(fd, &chk, sizeof(chk), (off_t)addr);
    printf("readback=%08x\n", chk);
    close(fd);
    if (attach) ptrace(PTRACE_DETACH, pid, NULL, NULL);
    return chk == newword ? 0 : 9;
}
