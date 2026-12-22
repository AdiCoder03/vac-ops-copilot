FROM python:3.12-slim
WORKDIR /app
RUN pip install --no-cache-dir kafka-python-ng==2.2.3
COPY vacuum_sim.py /app/vacuum_sim.py
CMD ["python3", "-u", "/app/vacuum_sim.py"]
