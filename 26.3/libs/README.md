# AudioPlayer compile dependency

The build compiles against **AudioPlayer 2.5.2+26.3**, but that jar is **not**
redistributed in this repository because AudioPlayer is All Rights Reserved.

Download it from Modrinth:

https://modrinth.com/mod/audioplayer/version/fabric-2.5.2+26.3

Place the file here:

```text
26.3/libs/audioplayer-fabric-2.5.2+26.3.jar
```

Then build with:

```bash
./gradlew :26.3:build
```

The output is `26.3/build/libs/jukeboxgui-26.3-4.4.0-playlist1.jar`.

The released jar is already built and does not bundle AudioPlayer; the server
installs AudioPlayer separately.
