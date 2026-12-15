import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { componentViews, SystemMonitoring } from './system-monitoring';

const health = {
  status: 'DOWN',
  checkedAt: '2026-12-15T10:00:00Z',
  components: [
    { name: 'db', status: 'UP', millis: 4 },
    { name: 'elasticsearch', status: 'DOWN', millis: 101 },
    { name: 'customCheck', status: 'UP', millis: 1 },
  ],
};

describe('SystemMonitoring', () => {
  let http: HttpTestingController;

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [SystemMonitoring],
      providers: [provideHttpClient(), provideHttpClientTesting()],
    }).compileComponents();
    http = TestBed.inject(HttpTestingController);
  });

  it('names known checks plainly and keeps unknown ones as sent', () => {
    const views = componentViews(health);
    expect(views.map((v) => v.label)).toEqual(['Database', 'Name search', 'customCheck']);
    expect(views.map((v) => v.up)).toEqual([true, false, true]);
  });

  it('says how many checks fail and shows each one', async () => {
    const fixture = TestBed.createComponent(SystemMonitoring);
    fixture.detectChanges();
    TestBed.tick();
    http.expectOne('/api/v1/system/health').flush(health);
    http.expectOne('/api/v1/lists/versions').flush([]);
    await fixture.whenStable();
    fixture.detectChanges();
    const view = fixture.nativeElement as HTMLElement;

    expect(view.querySelector('.overall')?.textContent).toContain('1 of 3 checks failing');
    expect(view.querySelectorAll('.tile')).toHaveLength(3);
    expect(view.querySelector('.tile[data-up="false"]')?.textContent).toContain('101 ms');
    fixture.destroy();
  });
});
