#!/bin/sh
set -eu

source=/data/NewYork.osm.pbf
graph=/data/graph
if [ -s "$graph/NewYork.osrm.mldgr" ]; then
    echo 'Reusing the prepared New York road graph.'
    exit 0
fi
if [ ! -s "$source" ]; then
    echo 'NewYork.osm.pbf is missing. Run infra/osrm/prepare.ps1 first.' >&2
    exit 1
fi
if [ -e "$graph" ]; then
    echo 'The existing graph directory is incomplete. Move it aside before retrying.' >&2
    exit 1
fi

# Publish the graph directory only after all three preparation commands succeed.
work=$(mktemp -d /data/graph-build.XXXXXX)
trap 'rm -rf -- "$work"' EXIT
trap 'exit 1' INT TERM
cp "$source" "$work/NewYork.osm.pbf"
osrm-extract -p /opt/car.lua "$work/NewYork.osm.pbf"
osrm-partition "$work/NewYork.osrm"
osrm-customize "$work/NewYork.osrm"
test -s "$work/NewYork.osrm.mldgr"
rm -- "$work/NewYork.osm.pbf"
mv -T -- "$work" "$graph"
echo 'New York road graph is ready.'
