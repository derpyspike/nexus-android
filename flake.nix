{
  description = "jentastic-android build environment (JDK 25 + Android SDK 37.2)";

  inputs.nixpkgs.url = "github:nixos/nixpkgs/nixos-unstable";

  outputs =
    { self, nixpkgs }:
    let
      system = "x86_64-linux";

      pkgs = import nixpkgs {
        inherit system;
        config.allowUnfree = true;
      };

      lib = pkgs.lib;

      # nixpkgs' androidenv snapshot stops at android-37.0, but this project
      # compiles against API 37.2 (config.properties: COMPILE_SDK=37,
      # COMPILE_SDK_MINOR=2). Add the missing platform from Google's
      # repository2-3.xml to the catalog before composing the SDK.
      androidRepo = lib.recursiveUpdate
        (builtins.fromJSON (
          builtins.readFile (pkgs.path + "/pkgs/development/mobile/androidenv/repo.json")
        ))
        {
          packages.platforms."37.2" = {
            archives = [
              {
                arch = "all";
                os = "all";
                url = "https://dl.google.com/android/repository/platform-37.2_r01.zip";
                sha1 = "4bec12a02162ff6852df50b5fcf8ee762b050966";
                size = 68056472;
              }
            ];
            displayName = "Android SDK Platform 37.2";
            last-available-day = 20594;
            license = "android-sdk-license";
            name = "platforms";
            path = "platforms/android-37.2";
            revision = "37.2";
            revision-details."major:0" = "1";
            type-details = {
              "api-level:0" = "37.2";
              "base-extension:3" = "true";
              "codename:1" = { };
              "element-attributes"."xsi:type" = "ns11:platformDetailsType";
              "extension-level:2" = "24";
              "layoutlib:4"."element-attributes".api = "15";
            };
          };
        };

      androidRepoJson = pkgs.writeText "android-repo-37.2.json" (builtins.toJSON androidRepo);

      android = pkgs.androidenv.override { licenseAccepted = true; };

      androidSdk = android.composeAndroidPackages {
        repoJson = androidRepoJson;
        platformVersions = [ "37.2" ];
        buildToolsVersions = [
          "36.0.0"
          "37.0.0"
        ];
        includeCmake = false;
        includeEmulator = false;
        includeNDK = false;
      };

      sdkRoot = "${androidSdk.androidsdk}/libexec/android-sdk";
      jdk = pkgs.jdk25;
      # desktopApp pins packaging to a JetBrains Runtime 25 toolchain because
      # ProGuard needs the jmods that Temurin/openjdk 25 no longer ships.
      jetbrainsJdk = pkgs.jetbrains.jdk;
      buildTools = "36.0.0";
    in
    {
      devShells.${system}.default = pkgs.mkShell {
        name = "jentastic-android";
        meta.description = "Meshtastic Android fork build environment (JDK 25, SDK 37.2)";

        packages = with pkgs; [
          jdk
          jetbrainsJdk
          androidSdk.androidsdk
          git
          gnumake
          unzip
          zip
          which
          file
          cacert
          curl
          wget
          jq
          ripgrep
          python3

          # Skiko/Compose UI tests load libGL and X11 at runtime.
          libglvnd
          mesa
          xorg.libX11
          xorg.libXext
          xorg.libXrender
          xorg.libXi
          xorg.libXcursor
          xorg.libXrandr
          fontconfig
          freetype
          alsa-lib

          # The desktop app's Linux notifications are JNA bindings against libnotify,
          # and Compose Desktop/Skiko is X11-only, so an XWayland server is needed on
          # Wayland compositors (niri here) to run the window.
          libnotify
          xwayland-satellite
        ];

        JAVA_HOME = "${jdk.home}";
        ANDROID_HOME = sdkRoot;
        ANDROID_SDK_ROOT = sdkRoot;
        LD_LIBRARY_PATH = lib.makeLibraryPath [
          pkgs.libglvnd
          pkgs.mesa
          pkgs.xorg.libX11
          pkgs.xorg.libXext
          pkgs.xorg.libXrender
          pkgs.xorg.libXi
          pkgs.xorg.libXcursor
          pkgs.xorg.libXrandr
          pkgs.fontconfig
          pkgs.freetype
          pkgs.alsa-lib
          pkgs.libnotify
        ];

        shellHook = ''
          repo_root=$(git rev-parse --show-toplevel 2>/dev/null || echo "$PWD")
          export GRADLE_USER_HOME="$repo_root/.gradle-nix"
          mkdir -p "$GRADLE_USER_HOME"

          # On NixOS the aapt2 binary that AGP downloads from Maven cannot run
          # (no /lib64/ld-linux-*). Point Gradle at the SDK's aapt2 instead.
          AAPT2="${sdkRoot}/build-tools/${buildTools}/aapt2"
          printf '%s\n' \
            "android.aapt2FromMavenOverride=$AAPT2" \
            "org.gradle.java.installations.paths=${jdk.home},${jetbrainsJdk.home}" \
            > "$GRADLE_USER_HOME/gradle.properties"

          echo "jentastic-android devshell"
          echo "  JAVA_HOME=$JAVA_HOME"
          echo "  ANDROID_HOME=$ANDROID_HOME"
          echo "  GRADLE_USER_HOME=$GRADLE_USER_HOME"
          echo "  API 37.2: $(test -d "$ANDROID_HOME/platforms/android-37.2" && echo yes || echo MISSING)"
        '';
      };
    };
}
