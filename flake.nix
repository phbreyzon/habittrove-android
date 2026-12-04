{
  description = "HabitTrove Android - local-first HabitTrove client";

  inputs = {
    nixpkgs.url = "github:NixOS/nixpkgs/nixos-unstable";
    flake-utils.url = "github:numtide/flake-utils";
  };

  outputs = { self, nixpkgs, flake-utils }:
    flake-utils.lib.eachDefaultSystem (system:
      let
        pkgs = import nixpkgs {
          inherit system;
          config = {
            allowUnfree = true;
            android_sdk.accept_license = true;
          };
        };

        androidComposition = pkgs.androidenv.composeAndroidPackages {
          platformVersions = [ "35" ];
          buildToolsVersions = [ "35.0.0" ];
          includeNDK = false;
          includeEmulator = false;
          includeSystemImages = false;
          includeSources = false;
        };

        androidSdk = androidComposition.androidsdk;
        jdk = pkgs.jdk17;
      in
      {
        devShells.default = pkgs.mkShell {
          name = "habittrove-android";

          JAVA_HOME = "${jdk.home}";
          ANDROID_HOME = "${androidSdk}/libexec/android-sdk";
          ANDROID_SDK_ROOT = "${androidSdk}/libexec/android-sdk";
          GRADLE_OPTS = "-Dorg.gradle.project.android.aapt2FromMavenOverride=${androidSdk}/libexec/android-sdk/build-tools/35.0.0/aapt2";

          packages = [
            jdk
            pkgs.gradle
            androidSdk
            pkgs.ktlint
            pkgs.nixpkgs-fmt
          ];

          shellHook = ''
            echo "HabitTrove Android dev shell"
            echo "  java:    $(java -version 2>&1 | head -1)"
            echo "  gradle:  $(gradle --version 2>/dev/null | grep '^Gradle ' || true)"
            echo "  ANDROID_HOME=$ANDROID_HOME"
          '';
        };
      });
}
