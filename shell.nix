{ pkgs ? import <nixpkgs> {} }:

pkgs.mkShell {
    buildInputs = with pkgs; [
      jdk21
      libargon2
      bash
      yaml-language-server
      docker
      docker-compose
    ];
}
