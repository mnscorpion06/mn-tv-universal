/* Android TV Device Adapter for CleanFrame (bridges FrameDevice to AndroidBridge). */
(function () {
  'use strict';

  var BRAND_PACKAGES = {
    stremio: 'com.stremio.one',
    youtube: 'com.google.android.youtube.tv',
    netflix: 'com.netflix.mediaclient',
    disneyplus: 'com.disney.disneyplus',
    primevideo: 'com.amazon.amazonvideo.livingroom',
    appletv: 'com.apple.atve.androidtv.appletv',
    hbomax: 'com.wbd.stream',
    spotify: 'com.spotify.tv.android',
    tubi: 'com.tubitv'
  };

  function bridge() {
    return window.AndroidBridge || null;
  }

  function launchApp(id, done) {
    var b = bridge();
    if (!b) {
      done({ message: 'Open CleanFrame on Android TV to launch apps.' });
      return;
    }
    try {
      var err = b.launchApp(String(id || ''));
      done(err ? { message: err } : null);
    } catch (e) {
      done({ message: 'Could not open this application.' });
    }
  }

  function launch(brand, done) {
    var pkg = BRAND_PACKAGES[brand] || brand;
    if (!pkg) {
      done({ message: 'This app has no launch target.' });
      return;
    }
    launchApp(pkg, done);
  }

  function art(done) {
    if (window.CleanFrameOpenWallpapers) {
      window.CleanFrameOpenWallpapers();
      done(null);
      return;
    }
    done(null);
  }

  function home(done) {
    var b = bridge();
    if (!b) {
      done({ message: 'MN TV launcher is unavailable.' });
      return;
    }
    try {
      var err = b.openPrimaryHome();
      done(err ? { message: err } : null);
    } catch (e) {
      done({ message: 'Could not open MN TV Home.' });
    }
  }

  function settings(done) {
    var b = bridge();
    if (!b) {
      done({ message: 'Android TV Settings unavailable.' });
      return;
    }
    try {
      var err = b.openSystemSettings();
      done(err ? { message: err } : null);
    } catch (e) {
      done({ message: 'Could not open Android TV Settings.' });
    }
  }

  function apps(done) {
    var b = bridge();
    if (!b) {
      done(null, []);
      return;
    }
    try {
      var raw = b.getInstalledAppsJson();
      var list = JSON.parse(raw || '[]');
      done(null, Array.isArray(list) ? list : []);
    } catch (e) {
      done({ message: 'Could not read installed Android apps.' });
    }
  }

  function sources(done) {
    done(null, []);
  }

  function setSource(port, done) {
    done({ message: 'Use your TV remote Source button to change HDMI inputs.' });
  }

  function cancelSource() {}

  window.FrameDevice = {
    launch: launch,
    launchApp: launchApp,
    art: art,
    home: home,
    settings: settings,
    apps: apps,
    sources: sources,
    setSource: setSource,
    cancelSource: cancelSource
  };
}());
