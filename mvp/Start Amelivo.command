#!/bin/zsh
cd -- "${0:A:h}"
export PATH="/opt/homebrew/bin:/usr/local/bin:$PATH"
python3 tools/start_milo.py
printf '\nPress Return to close this window. The local AI server will keep running.\n'
read -r milo_close
