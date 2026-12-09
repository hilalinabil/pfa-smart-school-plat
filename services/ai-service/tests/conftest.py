import pytest
from testcontainers.community.postgres import PostgresContainer

# Same image as compose.yaml, so tests run against the same PostgreSQL and pgvector versions.
PGVECTOR_IMAGE = "pgvector/pgvector:0.8.7-pg17"


@pytest.fixture(scope="session")
def postgres():
    with PostgresContainer(PGVECTOR_IMAGE, driver=None) as container:
        yield container


@pytest.fixture
def conninfo(postgres):
    """A fresh, empty database per test (created from template0 on the shared container)."""
    import uuid

    import psycopg
    admin = (f"host={postgres.get_container_host_ip()} port={postgres.get_exposed_port(5432)} "
             f"user={postgres.username} password={postgres.password}")
    name = f"t_{uuid.uuid4().hex[:12]}"
    with psycopg.connect(admin + f" dbname={postgres.dbname}", autocommit=True) as conn:
        conn.execute(f'CREATE DATABASE "{name}"')
    yield admin + f" dbname={name}"
    with psycopg.connect(admin + f" dbname={postgres.dbname}", autocommit=True) as conn:
        conn.execute(f'DROP DATABASE "{name}" WITH (FORCE)')


# Same Kafka image as compose.yaml (KRaft, single node).
KAFKA_IMAGE = "apache/kafka:4.3.2"


@pytest.fixture(scope="session")
def kafka_bootstrap():
    import socket

    from testcontainers.core.container import DockerContainer
    from testcontainers.core.wait_strategies import LogMessageWaitStrategy

    with socket.socket() as s:            # a free host port, advertised as-is to the client
        s.bind(("127.0.0.1", 0))
        port = s.getsockname()[1]
    container = (DockerContainer(KAFKA_IMAGE)
                 .with_bind_ports(port, port)
                 .with_env("KAFKA_NODE_ID", "1")
                 .with_env("KAFKA_PROCESS_ROLES", "broker,controller")
                 .with_env("KAFKA_LISTENERS", f"PLAINTEXT://:{port},CONTROLLER://:9093")
                 .with_env("KAFKA_ADVERTISED_LISTENERS", f"PLAINTEXT://localhost:{port}")
                 .with_env("KAFKA_CONTROLLER_LISTENER_NAMES", "CONTROLLER")
                 .with_env("KAFKA_LISTENER_SECURITY_PROTOCOL_MAP", "CONTROLLER:PLAINTEXT,PLAINTEXT:PLAINTEXT")
                 .with_env("KAFKA_CONTROLLER_QUORUM_VOTERS", "1@localhost:9093")
                 .with_env("KAFKA_OFFSETS_TOPIC_REPLICATION_FACTOR", "1")
                 .with_env("KAFKA_TRANSACTION_STATE_LOG_REPLICATION_FACTOR", "1")
                 .with_env("KAFKA_TRANSACTION_STATE_LOG_MIN_ISR", "1")
                 .with_env("KAFKA_GROUP_INITIAL_REBALANCE_DELAY_MS", "0")
                 .waiting_for(LogMessageWaitStrategy("Kafka Server started").with_startup_timeout(90)))
    with container:
        yield f"localhost:{port}"
