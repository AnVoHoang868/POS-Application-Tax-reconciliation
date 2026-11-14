# Postgres 16 with pgvector (M13 RAG: vector search over tax documents).
# pgvector is compiled into the same Alpine image the dev volume was created with. The Debian-based
# pgvector/pgvector image uses glibc, which sorts en_US.utf8 text differently from musl: text indexes on
# the existing volume would need a dump/restore on every machine.
FROM postgres:16-alpine

ARG PGVECTOR_VERSION=v0.8.7

# OPTFLAGS="" avoids -march=native (image must run on any CPU); with_llvm=no skips JIT bitcode, which
# would need the exact clang version Postgres was built with.
RUN apk add --no-cache --virtual .build-deps git build-base \
    && git clone --branch "$PGVECTOR_VERSION" --depth 1 https://github.com/pgvector/pgvector.git /tmp/pgvector \
    && make -C /tmp/pgvector OPTFLAGS="" with_llvm=no \
    && make -C /tmp/pgvector OPTFLAGS="" with_llvm=no install \
    && rm -rf /tmp/pgvector \
    && apk del .build-deps
