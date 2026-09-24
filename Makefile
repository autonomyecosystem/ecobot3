BOARD ?= d1mini_mx1919
.PHONY: all setup flash monitor test
all:
	./tools/build-firmware.sh $(BOARD)
setup:
	./tools/setup-firmware.sh
flash:
	@test -n "$(PORT)" || (echo "Specify PORT=/dev/ttyUSB0" >&2; exit 2)
	./tools/build-firmware.sh $(BOARD) -p $(PORT) flash
monitor:
	@test -n "$(PORT)" || (echo "Specify PORT=/dev/ttyUSB0" >&2; exit 2)
	./tools/build-firmware.sh $(BOARD) -p $(PORT) monitor
test:
	./tools/test-firmware.sh
