#!/usr/bin/env bash

# Stop Preview if it is still viewing the PDF file as it sometimes gets confused when the file is rebuilt while it is running.
killall Preview
sleep 2

./clean.sh
sleep 2

# Note: Apparently it has to be built twice in order for references to be updated properly.
#       Of course if something goes wrong, the errors will be generated twice.
echo "-- pass 1 --------------------------------------------------------------------------------------------------------------"
pdflatex -cnf-line=max_print_line=178 main-menu-guide.tex
echo "-- pass 2 --------------------------------------------------------------------------------------------------------------"
pdflatex -cnf-line=max_print_line=178 main-menu-guide.tex
echo "-- done ----------------------------------------------------------------------------------------------------------------"

if [ ! -f main-menu-guide.pdf ]; then
    echo Something went wrong - the PDF file is missing.
else
    sleep 2
    open main-menu-guide.pdf
fi

