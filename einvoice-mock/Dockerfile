FROM python:3.12-slim

ENV PYTHONDONTWRITEBYTECODE=1 \
    PYTHONUNBUFFERED=1

WORKDIR /srv

COPY requirements.txt .
RUN pip install --no-cache-dir -r requirements.txt

COPY app ./app

# Runs as an unprivileged user. SQLite lives on its own volume (einvoice_mock_data), never in the POS database.
# A volume created by an older (root) image must be re-owned once: docker run --rm -v einvoice_mock_data:/data \
#   --user 0 <image> chown -R 10001:10001 /data
RUN useradd --system --uid 10001 --no-create-home mock && mkdir -p /data && chown mock /data
USER mock
VOLUME ["/data"]
ENV MOCK_DB_PATH=/data/mock.db
EXPOSE 8000

CMD ["uvicorn", "app.main:app", "--host", "0.0.0.0", "--port", "8000"]
