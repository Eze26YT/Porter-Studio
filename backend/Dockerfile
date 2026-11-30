FROM python:3.12-slim
ENV PYTHONDONTWRITEBYTECODE=1 PYTHONUNBUFFERED=1
WORKDIR /srv/porter
COPY requirements.txt .
RUN pip install --no-cache-dir -r requirements.txt
COPY app ./app
RUN useradd --create-home --uid 10001 porter && mkdir -p /var/lib/porter && chown -R porter:porter /srv/porter /var/lib/porter
USER porter
ENV PORTER_DATA_DIR=/var/lib/porter PORTER_DATABASE_PATH=/var/lib/porter/porter.sqlite3
EXPOSE 8080
CMD ["uvicorn", "app.main:app", "--host", "0.0.0.0", "--port", "8080", "--proxy-headers", "--forwarded-allow-ips=*"]
