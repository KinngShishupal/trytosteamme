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
  SafeAreaView,
  ScrollView,
  StatusBar,
  StyleSheet,
  Switch,
  Text,
  TouchableOpacity,
  View,
} from 'react-native';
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

function StatusRow({
  label,
  ok,
  actionLabel,
  onAction,
}: {
  label: string;
  ok: boolean;
  actionLabel?: string;
  onAction?: () => void;
}) {
  return (
    <View style={styles.statusRow}>
      <Text style={[styles.dot, {color: ok ? COLORS.ok : COLORS.bad}]}>
        {ok ? '●' : '○'}
      </Text>
      <Text style={styles.statusLabel}>{label}</Text>
      {actionLabel && onAction ? (
        <TouchableOpacity style={styles.smallBtn} onPress={onAction}>
          <Text style={styles.smallBtnText}>{actionLabel}</Text>
        </TouchableOpacity>
      ) : (
        <Text
          style={[styles.statusValue, {color: ok ? COLORS.ok : COLORS.bad}]}>
          {ok ? 'OK' : 'Needs setup'}
        </Text>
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
    const bg = await requestBackgroundLocation();
    if (bg !== 'granted') {
      Alert.alert(
        'Background location',
        'For a location fix to work after failed unlocks, choose "Allow all the time" for location in the app settings.',
      );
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
      'This immediately takes a front-camera photo and location, with a visible notification, and saves it locally. Nothing is uploaded.',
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

  const ready = adminActive;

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
          <Text style={styles.title}>tryToStealMe</Text>
        </View>
        <Text style={styles.subtitle}>
          Visible, on-device intruder catcher. Captures stay on this phone —
          nothing is uploaded.
        </Text>

        {/* Setup */}
        <View style={styles.card}>
          <Text style={styles.cardTitle}>Setup</Text>
          <StatusRow
            label="Device Admin (watch failed unlocks)"
            ok={adminActive}
            actionLabel={adminActive ? 'Disable' : 'Enable'}
            onAction={async () => {
              if (adminActive) {
                await Security.removeAdmin();
              } else {
                await Security.requestAdmin();
              }
              setTimeout(refresh, 800);
            }}
          />
          <StatusRow
            label="Ignore battery optimization"
            ok={battOk}
            actionLabel={battOk ? undefined : 'Fix'}
            onAction={
              battOk
                ? undefined
                : async () => {
                    await Security.requestIgnoreBatteryOptimizations();
                    setTimeout(refresh, 800);
                  }
            }
          />
          <StatusRow
            label="Camera / location / notification permissions"
            ok={ready}
            actionLabel="Grant"
            onAction={grantPermissions}
          />
          <TouchableOpacity
            style={styles.linkBtn}
            onPress={Security.openAppSettings}>
            <Text style={styles.linkText}>Open app settings</Text>
          </TouchableOpacity>
        </View>

        {/* Behaviour */}
        <View style={styles.card}>
          <Text style={styles.cardTitle}>Behaviour</Text>
          <View style={styles.statusRow}>
            <Text style={styles.statusLabel}>
              Armed (capture on failed unlocks)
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
            <Text style={styles.testBtnText}>Run a test capture</Text>
          </TouchableOpacity>
        </View>

        {/* Backup */}
        <View style={styles.card}>
          <Text style={styles.cardTitle}>Backup to Google Drive</Text>
          <Text style={styles.cardNote}>
            Keep a copy off the phone so you still have it if the device is
            lost. Pick one of the two ways below.
          </Text>

          {/* Option 1: automatic Drive API */}
          <Text style={styles.optionLabel}>Automatic (recommended)</Text>
          <Text style={styles.cardNote}>
            Sign in once; the app creates a "tryToStealMe" folder in your Drive
            and uploads every incident into a dated sub-folder — no picking.
          </Text>
          <View style={styles.statusRow}>
            <Text
              style={[
                styles.dot,
                {color: driveAccount ? COLORS.ok : COLORS.bad},
              ]}>
              {driveAccount ? '●' : '○'}
            </Text>
            <Text style={styles.statusLabel} numberOfLines={1}>
              {driveAccount ?? 'Not connected'}
            </Text>
            <TouchableOpacity
              style={styles.smallBtn}
              onPress={driveAccount ? disconnectDrive : connectDrive}>
              <Text style={styles.smallBtnText}>
                {driveAccount ? 'Disconnect' : 'Connect'}
              </Text>
            </TouchableOpacity>
          </View>

          {/* Option 2: manual folder picker */}
          <Text style={[styles.optionLabel, styles.optionLabelSpaced]}>
            Or choose a folder manually
          </Text>
          <Text style={styles.cardNote}>
            Pick any folder you can write to; the app makes a "tryToStealMe"
            folder inside it. Used only when Drive above isn't connected.
          </Text>
          <View style={styles.statusRow}>
            <Text
              style={[
                styles.dot,
                {color: backupFolder ? COLORS.ok : COLORS.bad},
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
      </ScrollView>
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
  thumb: {width: 72, height: 96, borderRadius: 8, backgroundColor: COLORS.line},
  thumbEmpty: {alignItems: 'center', justifyContent: 'center'},
  thumbEmptyText: {color: COLORS.sub, fontSize: 11},
  incidentBody: {flex: 1, marginLeft: 12},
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
});

export default App;
