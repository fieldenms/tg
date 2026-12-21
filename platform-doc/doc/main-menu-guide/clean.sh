#!/usr/bin/env bash
echo -n "deleting aux ... "
find . -name \*.aux -exec rm {} \;
echo -n "log ... "
find . -name \*.log -exec rm {} \;
echo -n "out ... "
find . -name \*.out -exec rm {} \;
echo -n "pdf ... "
find . -name \*.pdf -exec rm {} \;
echo -n "toc ... "
find . -name \*.toc -exec rm {} \;
echo -n ".DS_Store ... "
find . -name .DS_Store -exec rm {} \;
echo "done"

