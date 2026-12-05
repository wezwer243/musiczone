# Third-party notices — ZoneMusic

ZoneMusic bundles the following libraries inside its jar (jar-in-jar). Their licenses apply to those components.
ZoneMusic itself does not include any music files or user-made zone packs.

| Component | Version | License | Source |
|---|---|---|---|
| lavaplayer (`dev.arbjerg:lavaplayer`, `lava-common`) | 2.2.7 | Apache License 2.0 | https://github.com/lavalink-devs/lavaplayer |
| lavaplayer-natives (`dev.arbjerg:lavaplayer-natives`, trimmed to win-x86-64 / darwin / linux-x86-64 / linux-aarch64) | 2.2.7 | Apache License 2.0; bundled native codecs: mpg123 (LGPL-2.1), Opus (BSD-3-Clause), Vorbis (BSD-3-Clause), libsamplerate (BSD-2-Clause), Fraunhofer FDK AAC (FDK AAC License) | https://github.com/lavalink-devs/lavaplayer |
| youtube-source (`dev.lavalink.youtube:v2`, `common`) | f45bbb7a-SNAPSHOT (2026-08-19) | Apache License 2.0 | https://github.com/lavalink-devs/youtube-source |
| Rhino (`org.mozilla:rhino`, `rhino-engine`) | 1.7.15 | Mozilla Public License 2.0 | https://github.com/mozilla/rhino |
| jsoup | 1.16.1 | MIT License | https://jsoup.org |
| JSON-java (`org.json:json`) | 20240303 | Public Domain (JSON License removed in 20230227+) | https://github.com/stleary/JSON-java |
| nanojson | 1.7 | Apache License 2.0 | https://github.com/mmastrac/nanojson |
| JetBrains Annotations | 24.0.0 | Apache License 2.0 | https://github.com/JetBrains/java-annotations |

Bundled only in the jars for Minecraft versions that do not ship them:

| Component | Version | License | In which jars |
|---|---|---|---|
| Jackson (`jackson-core`, `jackson-annotations`, `jackson-databind`) | 2.13.4 (databind 2.13.4.2) | Apache License 2.0 | `+mc1.21.1`, `+mc1.21.11` |
| Apache HttpClient / HttpCore | 4.5.14 / 4.4.16 | Apache License 2.0 | `+mc1.21.11` |
| Apache Commons Logging | 1.2 | Apache License 2.0 | `+mc1.21.11` |

The following are used but **not** bundled where Minecraft already ships them:
Jackson (Apache-2.0), Apache HttpClient / HttpCore (Apache-2.0), Apache Commons IO / Codec / Logging (Apache-2.0), SLF4J (MIT).

## License texts

### Apache License 2.0
Licensed under the Apache License, Version 2.0 (the "License"); you may not use this file except in compliance with the License.
You may obtain a copy of the License at http://www.apache.org/licenses/LICENSE-2.0.
Unless required by applicable law or agreed to in writing, software distributed under the License is distributed on an "AS IS" BASIS,
WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied. See the License for the specific language governing permissions and limitations under the License.

### Mozilla Public License 2.0 (Rhino)
This Source Code Form is subject to the terms of the Mozilla Public License, v. 2.0. If a copy of the MPL was not distributed with this file,
you can obtain one at https://mozilla.org/MPL/2.0/. Rhino source code is available at https://github.com/mozilla/rhino.

### MIT License (jsoup)
Copyright (c) 2009-2023 Jonathan Hedley <https://jsoup.org/>
Permission is hereby granted, free of charge, to any person obtaining a copy of this software and associated documentation files (the "Software"),
to deal in the Software without restriction, including without limitation the rights to use, copy, modify, merge, publish, distribute, sublicense,
and/or sell copies of the Software, and to permit persons to whom the Software is furnished to do so, subject to the following conditions:
The above copyright notice and this permission notice shall be included in all copies or substantial portions of the Software.
THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM, OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE SOFTWARE.

### GNU Lesser General Public License 2.1 (mpg123, inside lavaplayer-natives)
mpg123 is licensed under the LGPL 2.1 (https://www.gnu.org/licenses/old-licenses/lgpl-2.1.html) and is distributed as a separately loadable
native library (`libmpg123-0.dll` / linked into `libconnector`). Source: https://www.mpg123.de/. The library can be replaced by the user.

### BSD licenses (Opus, Vorbis, libsamplerate, inside lavaplayer-natives)
Redistribution and use in source and binary forms, with or without modification, are permitted provided that the conditions of the respective
BSD licenses are met. See https://opus-codec.org/license/, https://xiph.org/vorbis/, https://github.com/libsndfile/libsamplerate.

### Fraunhofer FDK AAC Codec Library (AAC decoder, inside lavaplayer-natives)
The AAC decoder in lavaplayer-natives is based on the Fraunhofer FDK AAC Codec Library for Android,
© Fraunhofer-Gesellschaft zur Förderung der angewandten Forschung e.V. It is distributed under the
"Software License for The Fraunhofer FDK AAC Codec Library for Android" (https://github.com/mstorsjo/fdk-aac/blob/master/NOTICE).
That license grants no patent rights; users may need patent licenses for AAC in some jurisdictions.

## YouTube
YouTube playback is provided by youtube-source, which accesses YouTube's public web endpoints. ZoneMusic does not use OAuth, poToken, or any
YouTube account. Availability of YouTube playback depends on YouTube and may break without notice. Use at your own risk and in accordance with
YouTube's Terms of Service.
