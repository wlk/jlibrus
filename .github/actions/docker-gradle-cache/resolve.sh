#!/usr/bin/env bash
# The tasks of the Dockerfile's dependency layer; arguments go to Gradle. Nothing is compiled, as there: compiling would
# also download what resolveDependencies forgot, and only builds without this cache, such as a local one, would fail.
exec ./gradlew "$@" resolveDependencies :server:quarkusBuildAppModel \
  -x :librus-client:compileJava -x :server:compileJava --console=plain
