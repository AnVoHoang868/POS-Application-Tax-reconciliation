#!/bin/bash

GREEN='\033[0;32m'
BLUE='\033[0;34m'
YELLOW='\033[1;33m'
RED='\033[0;31m'
NC='\033[0m'

POSTAX_DIR="/home/anvo/POSTAX/PosTax-monorepo"

function show_help() {
    echo -e "${BLUE}====================================================${NC}"
    echo -e "${BLUE}   PosTax & Kinden Multi-Project Docker Manager     ${NC}"
    echo -e "${BLUE}====================================================${NC}"
    echo "Usage: ./dev.sh [command]"
    echo ""
    echo -e "${GREEN}PosTax Commands:${NC}"
    echo "  up             Start PosTax services (Backend: 8002, DB: 5433)"
    echo "  stop           Stop PosTax services"
    echo "  restart        Restart PosTax services"
    echo "  logs           View real-time logs of PosTax backend"
    echo "  test           Run pytest suite inside virtual environment"
    echo ""
    echo -e "${YELLOW}Kinden Commands:${NC}"
    echo "  kinden-stop    Pause running Kinden containers (frees RAM/CPU)"
    echo "  kinden-start   Resume Kinden containers"
    echo ""
    echo -e "${BLUE}System Commands:${NC}"
    echo "  status         Show running containers and port matrix"
    echo "  clean          Prune exited containers and unused build caches"
    echo ""
}

case "$1" in
    status)
        echo -e "${GREEN}--- Running Docker Containers ---${NC}"
        docker ps --format "table {{.Names}}\t{{.Status}}\t{{.Ports}}"
        ;;
    up)
        echo -e "${GREEN}Starting PosTax Services...${NC}"
        cd "$POSTAX_DIR" && docker compose up -d --build
        echo -e "${GREEN}✔ PosTax is live!${NC}"
        echo -e "  - Swagger Docs: ${BLUE}http://localhost:8002/docs${NC}"
        echo -e "  - Postgres DB:  ${BLUE}localhost:5433 (postax_db)${NC}"
        ;;
    stop)
        echo -e "${YELLOW}Stopping PosTax Services...${NC}"
        cd "$POSTAX_DIR" && docker compose stop
        ;;
    restart)
        echo -e "${YELLOW}Restarting PosTax Services...${NC}"
        cd "$POSTAX_DIR" && docker compose restart
        ;;
    logs)
        docker logs -f postax-backend
        ;;
    test)
        echo -e "${GREEN}Running PosTax Pytest suite...${NC}"
        cd "$POSTAX_DIR/backend" && /home/anvo/POSTAX/.venv/bin/pytest -v
        ;;
    kinden-stop)
        echo -e "${YELLOW}Pausing Kinden containers to free resources...${NC}"
        KINDEN_IDS=$(docker ps -q --filter name=kinden)
        if [ -n "$KINDEN_IDS" ]; then
            docker stop $KINDEN_IDS
            echo -e "${GREEN}✔ Kinden containers paused.${NC}"
        else
            echo "No running Kinden containers found."
        fi
        ;;
    kinden-start)
        echo -e "${GREEN}Resuming Kinden containers...${NC}"
        KINDEN_IDS=$(docker ps -a -q --filter name=kinden)
        if [ -n "$KINDEN_IDS" ]; then
            docker start $KINDEN_IDS
            echo -e "${GREEN}✔ Kinden containers started.${NC}"
        else
            echo "No Kinden containers found."
        fi
        ;;
    clean)
        echo -e "${YELLOW}Cleaning up exited containers...${NC}"
        docker container prune -f
        ;;
    *)
        show_help
        ;;
esac
