import {
  NativeEventEmitter,
  NativeModules,
  PermissionsAndroid,
  Platform,
} from 'react-native';

const {SecurityModule} = NativeModules;

if (!SecurityModule) {
  // Helps during development if the native module did not link.

  console.warn('SecurityModule native module is not available.');
}

export type IncidentLocation = {
  lat: number;
  lon: number;
  accuracyM: number;
  mapsLink: string;
};

export type Incident = {
  id: string;
  timestampMs: number;
  timeIso: string;
  reason: string;
  photo: boolean;
  photoPath: string | null;
  backPhoto?: boolean;
  backPhotoPath?: string | null;
  location: IncidentLocation | null;
  backedUp?: boolean;
  backupError?: string;
};

const emitter = SecurityModule ? new NativeEventEmitter(SecurityModule) : null;

export const Security = {
  // Device Admin
  isAdminActive: (): Promise<boolean> => SecurityModule.isAdminActive(),
  requestAdmin: (): Promise<boolean> => SecurityModule.requestAdmin(),
  removeAdmin: (): Promise<boolean> => SecurityModule.removeAdmin(),

  // Battery optimisation
  isIgnoringBatteryOptimizations: (): Promise<boolean> =>
    SecurityModule.isIgnoringBatteryOptimizations(),
  requestIgnoreBatteryOptimizations: (): Promise<boolean> =>
    SecurityModule.requestIgnoreBatteryOptimizations(),

  openAppSettings: (): Promise<boolean> => SecurityModule.openAppSettings(),

  // Settings
  getThreshold: (): Promise<number> => SecurityModule.getThreshold(),
  setThreshold: (value: number): Promise<number> =>
    SecurityModule.setThreshold(value),
  getFailCount: (): Promise<number> => SecurityModule.getFailCount(),
  isArmed: (): Promise<boolean> => SecurityModule.isArmed(),
  setArmed: (armed: boolean): Promise<boolean> =>
    SecurityModule.setArmed(armed),

  // Incidents (stored locally only)
  listIncidents: async (): Promise<Incident[]> => {
    const raw: string = await SecurityModule.listIncidents();
    try {
      return JSON.parse(raw) as Incident[];
    } catch {
      return [];
    }
  },
  deleteIncident: (id: string): Promise<boolean> =>
    SecurityModule.deleteIncident(id),
  deleteAllIncidents: (): Promise<boolean> =>
    SecurityModule.deleteAllIncidents(),
  simulateIncident: (): Promise<boolean> => SecurityModule.simulateIncident(),

  // Backup folder (e.g. a Google Drive folder, picked with the folder picker)
  isBackupConfigured: (): Promise<boolean> =>
    SecurityModule.isBackupConfigured(),
  getBackupFolder: (): Promise<string | null> =>
    SecurityModule.getBackupFolder(),
  // Returns the chosen folder's name, or null if the user cancelled.
  chooseBackupFolder: (): Promise<string | null> =>
    SecurityModule.chooseBackupFolder(),
  clearBackupFolder: (): Promise<boolean> => SecurityModule.clearBackupFolder(),

  // Automatic Google Drive backup (Drive API). Signs in once, then the app
  // auto-creates a "tryToStealMe" folder in Drive and uploads each incident.
  isDriveConnected: (): Promise<boolean> => SecurityModule.isDriveConnected(),
  getDriveAccount: (): Promise<string | null> =>
    SecurityModule.getDriveAccount(),
  // Resolves to the connected account's email, or rejects if sign-in fails.
  connectDrive: (): Promise<string | null> => SecurityModule.connectDrive(),
  disconnectDrive: (): Promise<boolean> => SecurityModule.disconnectDrive(),

  // Event when a capture finishes while the app is open
  onIncident: (cb: (id: string) => void) => {
    if (!emitter) {
      return {remove: () => {}};
    }
    return emitter.addListener('onIncident', cb);
  },
};

/** Request the runtime permissions the capture cycle needs. Returns a status map. */
export async function requestForegroundPermissions(): Promise<
  Record<string, string>
> {
  if (Platform.OS !== 'android') {
    return {};
  }
  const perms: string[] = [
    PermissionsAndroid.PERMISSIONS.CAMERA,
    PermissionsAndroid.PERMISSIONS.ACCESS_FINE_LOCATION,
  ];
  // POST_NOTIFICATIONS only exists on Android 13+
  if (Number(Platform.Version) >= 33) {
    perms.push(PermissionsAndroid.PERMISSIONS.POST_NOTIFICATIONS);
  }
  return PermissionsAndroid.requestMultiple(perms as any);
}

/**
 * Background location must be requested on its own, after foreground location is granted.
 * On Android 11+ the OS sends the user to Settings to pick "Allow all the time".
 */
export async function requestBackgroundLocation(): Promise<string> {
  if (Platform.OS !== 'android' || Number(Platform.Version) < 29) {
    return 'granted';
  }
  return PermissionsAndroid.request(
    PermissionsAndroid.PERMISSIONS.ACCESS_BACKGROUND_LOCATION as any,
  );
}
