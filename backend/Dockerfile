FROM python:3.12-slim

ENV PYTHONDONTWRITEBYTECODE=1 \
    PYTHONUNBUFFERED=1

WORKDIR /app

RUN apt-get update && apt-get install -y --no-install-recommends \
    curl \
    && rm -rf /var/lib/apt/lists/*

COPY requirements.txt .
RUN pip install --no-cache-dir -r requirements.txt

# Run as an unprivileged user (uid 1000 matches the usual host user, so the dev bind mount ./backend:/app stays writable
# for media uploads). A compromised process then has no root inside the container.
RUN useradd --uid 1000 --create-home --shell /usr/sbin/nologin app

COPY --chown=app:app . .

# The entrypoint lives outside /app so the dev bind mount (./backend:/app) cannot shadow it,
# and CRLF line endings (Windows checkouts) are stripped, otherwise "/bin/sh^M: not found".
RUN sed 's/\r$//' /app/entrypoint.sh > /usr/local/bin/docker-entrypoint.sh \
    && chmod +x /usr/local/bin/docker-entrypoint.sh

USER app

EXPOSE 8000

ENTRYPOINT ["/usr/local/bin/docker-entrypoint.sh"]
# `--reload` is dev-only: docker-compose.yml adds it
CMD ["uvicorn", "app.server:app", "--host", "0.0.0.0", "--port", "8000"]
