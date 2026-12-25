// Mirrors contracts/backend-api.yaml

export interface SystemStatus {
  mlAvailable: boolean;
  dbAvailable: boolean;
  demoMode: string;
  providers: { name: string; healthy: boolean }[];
  dataSources: {
    source: string;
    lastSuccessAt: string | null;
    lastErrorAt: string | null;
    lastError: string | null;
    recordsLastRun: number | null;
  }[];
}
