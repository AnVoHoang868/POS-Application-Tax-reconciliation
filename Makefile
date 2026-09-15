.PHONY: up stop restart status logs test kinden-stop kinden-start clean help

help:
	@./dev.sh

up:
	@./dev.sh up

stop:
	@./dev.sh stop

restart:
	@./dev.sh restart

status:
	@./dev.sh status

logs:
	@./dev.sh logs

test:
	@./dev.sh test

kinden-stop:
	@./dev.sh kinden-stop

kinden-start:
	@./dev.sh kinden-start

clean:
	@./dev.sh clean
