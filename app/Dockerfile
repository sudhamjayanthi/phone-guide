FROM eclipse-temurin:17.0.17_10-jdk-jammy

ENV ANDROID_HOME=/opt/android-sdk \
    ANDROID_SDK_ROOT=/opt/android-sdk \
    GRADLE_USER_HOME=/tmp/gradle \
    HOME=/tmp
ENV PATH="${ANDROID_HOME}/cmdline-tools/latest/bin:${ANDROID_HOME}/platform-tools:${PATH}"

RUN apt-get update && apt-get install -y --no-install-recommends \
        ca-certificates curl unzip git ninja-build \
    && rm -rf /var/lib/apt/lists/*
# Google's command-line tools archive, verified against developer.android.com/studio.
RUN curl -fL --retry 3 https://dl.google.com/android/repository/commandlinetools-linux-15859902_latest.zip -o /tmp/sdk.zip \
    && echo '4e4c464f145a7512b57d088ac6c278c03c9eea610886b35a5e0804e74eedf583  /tmp/sdk.zip' | sha256sum -c - \
    && mkdir -p "$ANDROID_HOME/cmdline-tools" \
    && unzip -q /tmp/sdk.zip -d /tmp/sdk \
    && mv /tmp/sdk/cmdline-tools "$ANDROID_HOME/cmdline-tools/latest" \
    && rm -rf /tmp/sdk /tmp/sdk.zip \
    && yes | sdkmanager --licenses >/dev/null \
    && sdkmanager 'platforms;android-35' 'build-tools;35.0.0' 'platform-tools' 'ndk;27.0.12077973' 'cmake;3.22.1' \
    && chmod -R a+rX "$ANDROID_HOME"

COPY . /opt/project
ENTRYPOINT ["/bin/sh", "/opt/project/tools/container-build.sh"]
CMD ["assembleDebug", "testDebugUnitTest"]
