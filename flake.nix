{
  description = "Get After It: run, hike, ski and workout tracker for Android";

  inputs = {
    nixpkgs.url = "github:NixOS/nixpkgs/nixos-unstable";
  };

  outputs = { nixpkgs, ... }@inputs:
    let
      system = "x86_64-linux";
      pkgs = import nixpkgs {
        inherit system;
        # The Android SDK is unfree and needs its license accepted.
        config = {
          allowUnfree = true;
          android_sdk.accept_license = true;
        };
      };
      # compileSdk 36 is required by PebbleKitAndroid2's androidx deps; the build-tools are AGP's default,
      # which it can't install into the store.
      androidSdk = (pkgs.androidenv.composeAndroidPackages {
        platformVersions = [ "36" ];
        buildToolsVersions = [ "35.0.0" ];
        includeNDK = false;
        includeSystemImages = false;
      }).androidsdk;
    in
    {
      devShells.${system}.default = pkgs.mkShellNoCC {
        packages = [
          pkgs.jdk21
          pkgs.betterleaks  # secret scan: .githooks/pre-commit
          androidSdk
        ];
        ANDROID_HOME = "${androidSdk}/libexec/android-sdk";
        # GitHub's runners set ANDROID_SDK_ROOT to their own SDK, and Gradle refuses two different paths.
        ANDROID_SDK_ROOT = "${androidSdk}/libexec/android-sdk";
        JAVA_HOME = "${pkgs.jdk21}/lib/openjdk";
        shellHook = ''
          PS1="(nix:getafterit) $PS1"
          git config core.hooksPath .githooks
        '';
      };
    };
}
