# Copyright 2026 Onsentia
#
# Licensed under the Apache License, Version 2.0 (the "License");
# you may not use this file except in compliance with the License.
# You may obtain a copy of the License at
#
# http://www.apache.org/licenses/LICENSE-2.0
#
# Unless required by applicable law or agreed to in writing, software
# distributed under the License is distributed on an "AS IS" BASIS,
# WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
# See the License for the specific language governing permissions and
# limitations under the License.

FROM --platform=$BUILDPLATFORM gradle:9.6.0-jdk17 AS builder

RUN mkdir /code
WORKDIR /code

ENV GRADLE_USER_HOME=/code/.gradlecache \
  GRADLE_OPTS="-Dorg.gradle.vfs.watch=false -Djdk.lang.Process.launchMechanism=vfork"

COPY ./gradle/libs.versions.toml /code/gradle/
COPY ./build.gradle.kts ./settings.gradle.kts ./gradle.properties /code/
COPY kafka-connect-huawei-source/build.gradle.kts /code/kafka-connect-huawei-source/
COPY huawei-library/build.gradle /code/huawei-library/

# Gradle 9 requires the directory of every included project to exist.
RUN mkdir -p /code/kafka-connect-fitbit-source /code/kafka-connect-rest-source /code/google-health-library \
    /code/kafka-connect-oura-source /code/oura-library

RUN gradle downloadDependencies copyDependencies

COPY ./kafka-connect-huawei-source/src/ /code/kafka-connect-huawei-source/src
COPY ./huawei-library/src/ /code/huawei-library/src

RUN gradle jar

FROM confluentinc/cp-kafka-connect-base:7.8.7

# Owned by appuser so the offsets file (CONNECT_OFFSET_STORAGE_FILE_FILENAME) can be written to
# the logs volume, which Docker initialises from this directory.
USER root
RUN mkdir -p /var/lib/kafka-connect-huawei-source/logs \
  && chown -R appuser:appuser /var/lib/kafka-connect-huawei-source
USER appuser

LABEL org.opencontainers.image.authors="yatharth.ranjan@kcl.ac.uk, yatharthranjan@onsentia.com"

LABEL description="Kafka Huawei Health Kit REST API Source connector"

ENV CONNECT_PLUGIN_PATH="/usr/share/java/kafka-connect/plugins" \
  WAIT_FOR_KAFKA="1"

# To isolate the classpath from the plugin path as recommended
COPY --from=builder /code/kafka-connect-huawei-source/build/third-party/*.jar ${CONNECT_PLUGIN_PATH}/kafka-connect-huawei-source/
COPY --from=builder /code/huawei-library/build/third-party/*.jar ${CONNECT_PLUGIN_PATH}/kafka-connect-huawei-source/

COPY --from=builder /code/kafka-connect-huawei-source/build/libs/*.jar ${CONNECT_PLUGIN_PATH}/kafka-connect-huawei-source/
COPY --from=builder /code/huawei-library/build/libs/*.jar ${CONNECT_PLUGIN_PATH}/kafka-connect-huawei-source/

# Load topics validator
COPY  --chown=appuser:appuser ./docker/ensure /etc/confluent/docker/ensure

# Load modified launcher
COPY  --chown=appuser:appuser ./docker/launch /etc/confluent/docker/launch

# Overwrite the log4j configuration to include Sentry monitoring.
COPY ./docker/log4j.properties.template /etc/confluent/docker/log4j.properties.template
# Copy Sentry monitoring jars.
COPY --from=builder /code/kafka-connect-huawei-source/build/third-party/sentry-* /etc/kafka-connect/jars
