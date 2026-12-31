/**
 * tryToStealMe — a VISIBLE, on-device intruder catcher.
 *
 * After a configurable number of failed unlock attempts it runs ONE capture cycle
 * (front-camera photo + one GPS fix), shows a visible notification while doing so, and
 * saves the result to this device only. Nothing is uploaded anywhere.
 */

import React, {useCallback, useEffect, useState} from 'react';
import {
  Alert,
  Image,
  Linking,
  Modal,
  PermissionsAndroid,
  SafeAreaView,
  ScrollView,
  StatusBar,
  StyleSheet,
  Switch,
  Text,
  TouchableOpacity,
  View,
} from 'react-native';
import {PRIVACY_EFFECTIVE, PRIVACY_POLICY} from './src/privacyPolicy';
import {HOW_TO_USE} from './src/howToUse';
import {
  Incident,
  Security,
  requestBackgroundLocation,
  requestForegroundPermissions,
} from './src/native/Security';

const COLORS = {
  bg: '#0e1116',
  card: '#171c24',
  text: '#e6edf3',
  sub: '#9aa7b4',
  ok: '#3fb950',
  bad: '#f85149',
  accent: '#58a6ff',
  line: '#232a33',
};

function Step({
  n,
  title,
  desc,
  done,
  actionLabel,
  onAction,
}: {
  n: string | number;
  title: string;
  desc: string;
  done: boolean;
  actionLabel?: string;
  onAction?: () => void;
}) {
  return (
    <View style={styles.step}>
      <View style={[styles.stepNum, done && styles.stepNumDone]}>
        <Text style={styles.stepNumText}>{done ? '✓' : n}</Text>
      </View>
      <View style={styles.stepBody}>
        <Text style={styles.stepTitle}>{title}</Text>
        <Text style={styles.stepDesc}>{desc}</Text>
      </View>
      {actionLabel && onAction ? (
        <TouchableOpacity
          style={[styles.smallBtn, done && styles.smallBtnGhost]}
          onPress={onAction}>
          <Text style={[styles.smallBtnText, done && styles.smallBtnGhostText]}>
            {actionLabel}
          </Text>
        </TouchableOpacity>
      ) : (
        <Text style={styles.stepDoneTag}>{done ? 'Done' : ''}</Text>
      )}
    </View>
  );
}

function App(): React.JSX.Element {
  const [adminActive, setAdminActive] = useState(false);
  const [battOk, setBattOk] = useState(false);
  const [armed, setArmed] = useState(true);
  const [threshold, setThreshold] = useState(3);
  const [incidents, setIncidents] = useState<Incident[]>([]);
  const [backupFolder, setBackupFolder] = useState<string | null>(null);
  const [driveAccount, setDriveAccount] = useState<string | null>(null);
  const [permsOk, setPermsOk] = useState(false);
  const [showPrivacy, setShowPrivacy] = useState(false);
  const [showGuide, setShowGuide] = useState(false);

  const refresh = useCallback(async () => {
    try {
      const [a, b, arm, th, list, folder, drive] = await Promise.all([
        Security.isAdminActive(),
        Security.isIgnoringBatteryOptimizations(),
        Security.isArmed(),
        Security.getThreshold(),
        Security.listIncidents(),
        Security.getBackupFolder(),
        Security.getDriveAccount(),
      ]);
      setAdminActive(a);
      setBattOk(b);
      setArmed(arm);
      setThreshold(th);
      setIncidents(list);
      setBackupFolder(folder);
      setDriveAccount(drive);
      const [cam, loc] = await Promise.all([
        PermissionsAndroid.check(PermissionsAndroid.PERMISSIONS.CAMERA),
        PermissionsAndroid.check(
          PermissionsAndroid.PERMISSIONS.ACCESS_FINE_LOCATION,
        ),
      ]);
      setPermsOk(cam && loc);
    } catch (e) {
      console.warn('refresh failed', e);
    }
  }, []);

  const chooseBackupFolder = useCallback(async () => {
    try {
      const name = await Security.chooseBackupFolder();
      if (name) {
        setBackupFolder(name);
      }
    } catch (e: any) {
      Alert.alert('Could not set backup folder', e?.message ?? 'Unknown error');
    }
  }, []);

  const clearBackupFolder = useCallback(async () => {
    await Security.clearBackupFolder();
    setBackupFolder(null);
  }, []);

  const connectDrive = useCallback(async () => {
    try {
      const email = await Security.connectDrive();
      setDriveAccount(email);
    } catch (e: any) {
      Alert.alert(
        'Could not connect Google Drive',
        (e?.message ?? 'Unknown error') +
          '\n\nAutomatic Drive backup needs a Google OAuth client set up for ' +
          'this app. Until then, use the manual folder option below.',
      );
    }
  }, []);

  const disconnectDrive = useCallback(async () => {
    await Security.disconnectDrive();
    setDriveAccount(null);
  }, []);

  useEffect(() => {
    refresh();
    const sub = Security.onIncident(() => refresh());
    return () => sub.remove();
  }, [refresh]);

  const grantPermissions = useCallback(async () => {
    await requestForegroundPermissions();
    // Prominent disclosure REQUIRED by Google Play before requesting background
    // location: it must explain that location is collected in the background
    // (even when the app is closed) and why, before the system prompt appears.
    const proceed = await new Promise<boolean>(resolve => {
      Alert.alert(
        'Allow location in the background',
        'Try to Steal Me collects this device\u2019s location in the background \u2014 ' +
          'even when the app is closed or not in use \u2014 to record where an ' +
          'incident happened after repeated failed unlock attempts. The location ' +
          'is saved once per incident and shown to you with the intruder photos. ' +
          'It is never tracked continuously.\n\nOn the next screen, please choose ' +
          '\u201CAllow all the time\u201D.',
        [
          {text: 'Not now', style: 'cancel', onPress: () => resolve(false)},
          {text: 'Continue', onPress: () => resolve(true)},
        ],
        {cancelable: false},
      );
    });
    if (proceed) {
      const bg = await requestBackgroundLocation();
      if (bg !== 'granted') {
        Alert.alert(
          'Background location',
          'For a location fix to work after failed unlocks, choose "Allow all the time" for location in the app settings.',
        );
      }
    }
    refresh();
  }, [refresh]);

  const changeThreshold = useCallback(
    async (delta: number) => {
      const next = Math.max(1, Math.min(10, threshold + delta));
      const saved = await Security.setThreshold(next);
      setThreshold(saved);
    },
    [threshold],
  );

  const toggleArmed = useCallback(async (value: boolean) => {
    const saved = await Security.setArmed(value);
    setArmed(saved);
  }, []);

  const runTest = useCallback(() => {
    Alert.alert(
      'Run a test capture?',
      'This immediately takes a front + back camera photo and a location, with a visible notification, and saves it locally.',
      [
        {text: 'Cancel', style: 'cancel'},
        {
          text: 'Run test',
          onPress: async () => {
            await Security.simulateIncident();
            setTimeout(refresh, 4000);
          },
        },
      ],
    );
  }, [refresh]);

  const deleteIncident = useCallback(
    (id: string) => {
      Alert.alert('Delete incident?', 'This removes it from the device.', [
        {text: 'Cancel', style: 'cancel'},
        {
          text: 'Delete',
          style: 'destructive',
          onPress: async () => {
            await Security.deleteIncident(id);
            refresh();
          },
        },
      ]);
    },
    [refresh],
  );

  const protectedOn = adminActive && permsOk && armed;
  const nextHint = !adminActive
    ? 'Start with Step 1 below.'
    : !permsOk
    ? 'Next: do Step 2 (allow camera & location).'
    : !armed
    ? 'Almost there — turn on "Arm" under "When it triggers".'
    : '';

  return (
    <SafeAreaView style={styles.safe}>
      <StatusBar barStyle="light-content" backgroundColor={COLORS.bg} />
      <ScrollView contentContainerStyle={styles.scroll}>
        <View style={styles.header}>
          <Image
            source={require('./src/assets/logo.png')}
            style={styles.logo}
            resizeMode="contain"
          />
          <Text style={styles.title}>Try to Steal Me</Text>
        </View>
        <Text style={styles.subtitle}>
          Visible, on-device intruder catcher. Captures stay on this phone
          unless you turn on cloud backup.
        </Text>

        {/* Readiness banner */}
        <View
          style={[
            styles.banner,
            protectedOn ? styles.bannerOn : styles.bannerOff,
          ]}>
          <Text style={styles.bannerTitle}>
            {protectedOn ? '🛡  Protection is ON' : '⚙  Finish setup'}
          </Text>
          <Text style={styles.bannerText}>
            {protectedOn
              ? `After ${threshold} failed unlocks, this phone takes front + back photos + location and alerts you.${
                  battOk
                    ? ''
                    : ' Tip: do Step 3 so it keeps running in the background.'
                }`
              : `Do the numbered steps below to start protecting this phone. ${nextHint}`}
          </Text>
        </View>

        {/* Get started */}
        <View style={styles.card}>
          <Text style={styles.cardTitle}>Get started</Text>
          <Step
            n={1}
            title="Turn on Device Admin"
            desc="Lets the app notice failed unlock attempts. Required. (To uninstall later, turn this off first.)"
            done={adminActive}
            actionLabel={adminActive ? 'Turn off' : 'Turn on'}
            onAction={async () => {
              if (adminActive) {
                await Security.removeAdmin();
              } else {
                await Security.requestAdmin();
              }
              setTimeout(refresh, 800);
            }}
          />
          <Step
            n={2}
            title="Allow camera & location"
            desc="So it can take the intruder photos (front + back) and a location fix. Choose “Allow all the time” for location. Required."
            done={permsOk}
            actionLabel={permsOk ? undefined : 'Allow'}
            onAction={permsOk ? undefined : grantPermissions}
          />
          <Step
            n={3}
            title="Allow unrestricted battery"
            desc="Stops Android from pausing the app in the background. Recommended."
            done={battOk}
            actionLabel={battOk ? undefined : 'Allow'}
            onAction={
              battOk
                ? undefined
                : async () => {
                    await Security.requestIgnoreBatteryOptimizations();
                    setTimeout(refresh, 800);
                  }
            }
          />
          <TouchableOpacity
            style={styles.linkBtn}
            onPress={Security.openAppSettings}>
            <Text style={styles.linkText}>
              A permission stuck? Open app settings
            </Text>
          </TouchableOpacity>
        </View>

        {/* When it triggers */}
        <View style={styles.card}>
          <Text style={styles.cardTitle}>When it triggers</Text>
          <Text style={styles.cardNote}>
            Capture runs only while “Arm” is on. Set how many wrong unlocks it
            waits for first.
          </Text>
          <View style={styles.statusRow}>
            <Text style={styles.statusLabel}>
              Arm (capture on failed unlocks)
            </Text>
            <Switch value={armed} onValueChange={toggleArmed} />
          </View>
          <View style={styles.statusRow}>
            <Text style={styles.statusLabel}>
              Failed attempts before capture
            </Text>
            <View style={styles.stepper}>
              <TouchableOpacity
                style={styles.stepBtn}
                onPress={() => changeThreshold(-1)}>
                <Text style={styles.stepBtnText}>−</Text>
              </TouchableOpacity>
              <Text style={styles.stepValue}>{threshold}</Text>
              <TouchableOpacity
                style={styles.stepBtn}
                onPress={() => changeThreshold(1)}>
                <Text style={styles.stepBtnText}>+</Text>
              </TouchableOpacity>
            </View>
          </View>
          <TouchableOpacity style={styles.testBtn} onPress={runTest}>
            <Text style={styles.testBtnText}>Run a test capture now</Text>
          </TouchableOpacity>
          <Text style={styles.cardHint}>
            Tip: a test capture is the easiest way to check everything works —
            and it's what first creates your Drive folder if backup is on.
          </Text>
        </View>

        {/* Backup */}
        <View style={styles.card}>
          <Text style={styles.cardTitle}>Cloud backup (optional)</Text>
          <Text style={styles.cardNote}>
            Keep a copy off the phone so you still have the evidence if the
            device is lost. Two ways — pick one.
          </Text>

          {/* Option 1: automatic Drive */}
          <Text style={styles.optionLabel}>
            Automatic — Google Drive (recommended)
          </Text>
          <View style={styles.howRow}>
            <Text style={styles.howNum}>1.</Text>
            <Text style={styles.howText}>
              Tap <Text style={styles.bold}>Connect</Text> and sign in with
              Google. On the permission screen, tap{' '}
              <Text style={styles.bold}>Allow</Text> so it can save to Drive.
            </Text>
          </View>
          <View style={styles.howRow}>
            <Text style={styles.howNum}>2.</Text>
            <Text style={styles.howText}>
              That's it. On the next capture the app makes a{' '}
              <Text style={styles.bold}>tryToStealMe</Text> folder in your Drive
              and uploads each incident into a dated sub-folder.
            </Text>
          </View>
          <View style={styles.statusRow}>
            <Text
              style={[
                styles.dot,
                {color: driveAccount ? COLORS.ok : COLORS.sub},
              ]}>
              {driveAccount ? '●' : '○'}
            </Text>
            <Text style={styles.statusLabel} numberOfLines={1}>
              {driveAccount ?? 'Not connected'}
            </Text>
            <TouchableOpacity
              style={[
                styles.smallBtn,
                driveAccount ? styles.smallBtnGhost : null,
              ]}
              onPress={driveAccount ? disconnectDrive : connectDrive}>
              <Text
                style={[
                  styles.smallBtnText,
                  driveAccount ? styles.smallBtnGhostText : null,
                ]}>
                {driveAccount ? 'Disconnect' : 'Connect'}
              </Text>
            </TouchableOpacity>
          </View>

          {/* Option 2: manual folder picker */}
          <Text style={[styles.optionLabel, styles.optionLabelSpaced]}>
            Advanced — pick a folder instead
          </Text>
          <Text style={styles.cardNote}>
            Choose any folder you can write to; the app makes a tryToStealMe
            folder inside it. Used only when Drive above isn't connected.
          </Text>
          <View style={styles.statusRow}>
            <Text
              style={[
                styles.dot,
                {color: backupFolder ? COLORS.ok : COLORS.sub},
              ]}>
              {backupFolder ? '●' : '○'}
            </Text>
            <Text style={styles.statusLabel} numberOfLines={1}>
              {backupFolder ?? 'No folder chosen'}
            </Text>
            <TouchableOpacity
              style={styles.smallBtn}
              onPress={chooseBackupFolder}>
              <Text style={styles.smallBtnText}>
                {backupFolder ? 'Change' : 'Choose'}
              </Text>
            </TouchableOpacity>
          </View>
          {backupFolder ? (
            <TouchableOpacity
              style={styles.linkBtn}
              onPress={clearBackupFolder}>
              <Text style={[styles.linkText, {color: COLORS.bad}]}>
                Stop using this folder
              </Text>
            </TouchableOpacity>
          ) : null}
        </View>

        {/* Incidents */}
        <View style={styles.card}>
          <View style={styles.incidentsHeader}>
            <Text style={styles.cardTitle}>Incidents ({incidents.length})</Text>
            <TouchableOpacity onPress={refresh}>
              <Text style={styles.linkText}>Refresh</Text>
            </TouchableOpacity>
          </View>

          {incidents.length === 0 ? (
            <Text style={styles.empty}>No incidents recorded yet.</Text>
          ) : (
            incidents.map(inc => (
              <View key={inc.id} style={styles.incident}>
                <View style={styles.thumbCol}>
                  {inc.photoPath ? (
                    <Image
                      source={{uri: 'file://' + inc.photoPath}}
                      style={styles.thumb}
                      resizeMode="cover"
                    />
                  ) : (
                    <View style={[styles.thumb, styles.thumbEmpty]}>
                      <Text style={styles.thumbEmptyText}>No photo</Text>
                    </View>
                  )}
                  <Text style={styles.thumbCap}>Front</Text>
                </View>
                {inc.backPhotoPath ? (
                  <View style={styles.thumbCol}>
                    <Image
                      source={{uri: 'file://' + inc.backPhotoPath}}
                      style={styles.thumb}
                      resizeMode="cover"
                    />
                    <Text style={styles.thumbCap}>Back</Text>
                  </View>
                ) : null}
                <View style={styles.incidentBody}>
                  <Text style={styles.incidentTime}>{inc.timeIso}</Text>
                  <Text style={styles.incidentReason}>{inc.reason}</Text>
                  {inc.location ? (
                    <TouchableOpacity
                      onPress={() => Linking.openURL(inc.location!.mapsLink)}>
                      <Text style={styles.mapLink}>Open location in Maps</Text>
                    </TouchableOpacity>
                  ) : (
                    <Text style={styles.noLoc}>No location</Text>
                  )}
                  <Text
                    style={[
                      styles.driveBadge,
                      {color: inc.backedUp ? COLORS.ok : COLORS.sub},
                    ]}>
                    {inc.backedUp
                      ? driveAccount
                        ? 'Backed up to Drive'
                        : 'Backed up'
                      : driveAccount || backupFolder
                      ? 'Not backed up'
                      : 'Local only'}
                  </Text>
                  {!inc.backedUp && inc.backupError ? (
                    <Text style={styles.backupError}>{inc.backupError}</Text>
                  ) : null}
                  <TouchableOpacity onPress={() => deleteIncident(inc.id)}>
                    <Text style={styles.deleteLink}>Delete</Text>
                  </TouchableOpacity>
                </View>
              </View>
            ))
          )}
        </View>

        <Text style={styles.footer}>
          This app shows a notification every time it captures and keeps
          everything on this device. It is meant for protecting a phone you own.
        </Text>
        <View style={styles.footerLinks}>
          <TouchableOpacity onPress={() => setShowGuide(true)}>
            <Text style={styles.privacyLinkText}>How to use</Text>
          </TouchableOpacity>
          <Text style={styles.footerDot}>·</Text>
          <TouchableOpacity onPress={() => setShowPrivacy(true)}>
            <Text style={styles.privacyLinkText}>Privacy policy</Text>
          </TouchableOpacity>
        </View>
      </ScrollView>

      <Modal
        visible={showGuide}
        animationType="slide"
        onRequestClose={() => setShowGuide(false)}>
        <SafeAreaView style={styles.safe}>
          <View style={styles.modalHeader}>
            <Text style={styles.modalTitle}>How to use</Text>
            <TouchableOpacity onPress={() => setShowGuide(false)}>
              <Text style={styles.modalClose}>Close</Text>
            </TouchableOpacity>
          </View>
          <ScrollView contentContainerStyle={styles.modalScroll}>
            <Text style={styles.modalBody}>{HOW_TO_USE}</Text>
          </ScrollView>
        </SafeAreaView>
      </Modal>

      <Modal
        visible={showPrivacy}
        animationType="slide"
        onRequestClose={() => setShowPrivacy(false)}>
        <SafeAreaView style={styles.safe}>
          <View style={styles.modalHeader}>
            <Text style={styles.modalTitle}>Privacy policy</Text>
            <TouchableOpacity onPress={() => setShowPrivacy(false)}>
              <Text style={styles.modalClose}>Close</Text>
            </TouchableOpacity>
          </View>
          <ScrollView contentContainerStyle={styles.modalScroll}>
            <Text style={styles.modalEffective}>
              Effective date: {PRIVACY_EFFECTIVE}
            </Text>
            <Text style={styles.modalBody}>{PRIVACY_POLICY}</Text>
          </ScrollView>
        </SafeAreaView>
      </Modal>
    </SafeAreaView>
  );
}

const styles = StyleSheet.create({
  safe: {flex: 1, backgroundColor: COLORS.bg},
  scroll: {padding: 16, paddingBottom: 48},
  header: {flexDirection: 'row', alignItems: 'center'},
  logo: {width: 44, height: 44, marginRight: 10},
  optionLabel: {
    color: COLORS.text,
    fontSize: 13,
    fontWeight: '700',
    marginBottom: 2,
  },
  optionLabelSpaced: {marginTop: 14},
  title: {color: COLORS.text, fontSize: 28, fontWeight: '800'},
  subtitle: {color: COLORS.sub, fontSize: 13, marginTop: 4, marginBottom: 16},
  card: {
    backgroundColor: COLORS.card,
    borderRadius: 14,
    padding: 14,
    marginBottom: 14,
    borderWidth: 1,
    borderColor: COLORS.line,
  },
  cardTitle: {
    color: COLORS.text,
    fontSize: 16,
    fontWeight: '700',
    marginBottom: 10,
  },
  cardNote: {color: COLORS.sub, fontSize: 12, lineHeight: 17, marginBottom: 8},
  cardHint: {
    color: COLORS.sub,
    fontSize: 11,
    lineHeight: 16,
    marginTop: 10,
    fontStyle: 'italic',
  },
  banner: {
    borderRadius: 14,
    padding: 14,
    marginBottom: 14,
    borderWidth: 1,
  },
  bannerOn: {backgroundColor: '#12241a', borderColor: COLORS.ok},
  bannerOff: {backgroundColor: '#1b2030', borderColor: COLORS.accent},
  bannerTitle: {
    color: COLORS.text,
    fontSize: 15,
    fontWeight: '800',
    marginBottom: 4,
  },
  bannerText: {color: COLORS.sub, fontSize: 12.5, lineHeight: 18},
  step: {
    flexDirection: 'row',
    alignItems: 'flex-start',
    paddingVertical: 10,
    borderTopWidth: 1,
    borderTopColor: COLORS.line,
  },
  stepNum: {
    width: 26,
    height: 26,
    borderRadius: 13,
    backgroundColor: COLORS.line,
    alignItems: 'center',
    justifyContent: 'center',
    marginRight: 10,
    marginTop: 1,
  },
  stepNumDone: {backgroundColor: COLORS.ok},
  stepNumText: {color: COLORS.text, fontWeight: '800', fontSize: 13},
  stepBody: {flex: 1, marginRight: 8},
  stepTitle: {color: COLORS.text, fontSize: 14, fontWeight: '700'},
  stepDesc: {color: COLORS.sub, fontSize: 12, lineHeight: 16, marginTop: 2},
  stepDoneTag: {
    color: COLORS.ok,
    fontSize: 12,
    fontWeight: '700',
    alignSelf: 'center',
  },
  smallBtnGhost: {
    backgroundColor: 'transparent',
    borderWidth: 1,
    borderColor: COLORS.line,
  },
  smallBtnGhostText: {color: COLORS.sub},
  howRow: {flexDirection: 'row', marginBottom: 6},
  howNum: {color: COLORS.accent, fontSize: 12, fontWeight: '800', width: 18},
  howText: {color: COLORS.sub, fontSize: 12, lineHeight: 17, flex: 1},
  bold: {color: COLORS.text, fontWeight: '700'},
  driveBadge: {fontSize: 11, marginTop: 6, fontWeight: '600'},
  backupError: {fontSize: 10, marginTop: 2, color: COLORS.bad},
  statusRow: {
    flexDirection: 'row',
    alignItems: 'center',
    paddingVertical: 8,
  },
  dot: {fontSize: 16, width: 20},
  statusLabel: {color: COLORS.text, flex: 1, fontSize: 14},
  statusValue: {fontSize: 12, fontWeight: '700'},
  smallBtn: {
    backgroundColor: COLORS.accent,
    paddingHorizontal: 12,
    paddingVertical: 6,
    borderRadius: 8,
  },
  smallBtnText: {color: '#06121f', fontWeight: '700', fontSize: 12},
  linkBtn: {marginTop: 8},
  linkText: {color: COLORS.accent, fontSize: 13, fontWeight: '600'},
  stepper: {flexDirection: 'row', alignItems: 'center'},
  stepBtn: {
    backgroundColor: COLORS.line,
    width: 34,
    height: 34,
    borderRadius: 8,
    alignItems: 'center',
    justifyContent: 'center',
  },
  stepBtnText: {color: COLORS.text, fontSize: 20, fontWeight: '700'},
  stepValue: {
    color: COLORS.text,
    fontSize: 18,
    fontWeight: '700',
    minWidth: 36,
    textAlign: 'center',
  },
  testBtn: {
    marginTop: 12,
    backgroundColor: COLORS.line,
    borderRadius: 10,
    paddingVertical: 12,
    alignItems: 'center',
  },
  testBtnText: {color: COLORS.accent, fontWeight: '700'},
  incidentsHeader: {
    flexDirection: 'row',
    justifyContent: 'space-between',
    alignItems: 'center',
    marginBottom: 10,
  },
  empty: {color: COLORS.sub, fontStyle: 'italic'},
  incident: {
    flexDirection: 'row',
    paddingVertical: 10,
    borderTopWidth: 1,
    borderTopColor: COLORS.line,
  },
  thumb: {width: 60, height: 80, borderRadius: 8, backgroundColor: COLORS.line},
  thumbEmpty: {alignItems: 'center', justifyContent: 'center'},
  thumbEmptyText: {color: COLORS.sub, fontSize: 10, textAlign: 'center'},
  thumbCol: {alignItems: 'center', marginRight: 8},
  thumbCap: {color: COLORS.sub, fontSize: 10, marginTop: 3},
  incidentBody: {flex: 1, marginLeft: 4},
  incidentTime: {color: COLORS.text, fontSize: 13, fontWeight: '700'},
  incidentReason: {color: COLORS.sub, fontSize: 12, marginTop: 2},
  mapLink: {
    color: COLORS.accent,
    fontSize: 13,
    marginTop: 6,
    fontWeight: '600',
  },
  noLoc: {color: COLORS.sub, fontSize: 12, marginTop: 6},
  deleteLink: {
    color: COLORS.bad,
    fontSize: 12,
    marginTop: 8,
    fontWeight: '600',
  },
  footer: {color: COLORS.sub, fontSize: 12, lineHeight: 18, marginTop: 4},
  footerLinks: {
    marginTop: 14,
    flexDirection: 'row',
    justifyContent: 'center',
    alignItems: 'center',
  },
  footerDot: {color: COLORS.sub, fontSize: 13, marginHorizontal: 10},
  privacyLinkText: {
    color: COLORS.accent,
    fontSize: 13,
    fontWeight: '600',
  },
  modalHeader: {
    flexDirection: 'row',
    justifyContent: 'space-between',
    alignItems: 'center',
    paddingHorizontal: 16,
    paddingVertical: 14,
    borderBottomWidth: 1,
    borderBottomColor: COLORS.line,
  },
  modalTitle: {color: COLORS.text, fontSize: 18, fontWeight: '800'},
  modalClose: {color: COLORS.accent, fontSize: 15, fontWeight: '700'},
  modalScroll: {padding: 16, paddingBottom: 48},
  modalEffective: {
    color: COLORS.sub,
    fontSize: 12,
    marginBottom: 12,
    fontStyle: 'italic',
  },
  modalBody: {color: COLORS.text, fontSize: 13, lineHeight: 20},
});

export default App;
