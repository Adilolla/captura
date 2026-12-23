import { CommonModule } from '@angular/common';
import { ChangeDetectorRef, Component } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { DomSanitizer, SafeHtml } from '@angular/platform-browser';

type Screen = 'landing' | 'intake' | 'analyzing' | 'confirm' | 'editor' | 'projects';
interface Fact { value: string; sourceId: string; sourceLabel: string; status: string }
interface Conflict { field: string; values: Fact[] }
interface Profile { name: string; industry: string; phone: string; email: string; location: string; services: string[]; description: string; evidence: Record<string, Fact[]>; conflicts: Conflict[] }
interface Site { templateId: string; primaryColor: string; headline: string; subheadline: string; about: string; cta: string; services: string[]; imageIds: string[]; logoId: string | null }
interface Asset { id: string; name: string; role: string; size: number; ocrText: string }
interface Issue { severity: string; target: string; message: string }
interface Project { id: string; state: string; notes: string; profile: Profile; site: Site; qa: {passed: boolean; issues: Issue[]}; warnings: string[]; slug: string | null; owned: boolean; hasUnpublishedChanges: boolean; assets: Asset[] }
interface Lead { id: string; name: string; phone: string; email: string; message: string; status: string; createdAt: string }
interface UploadItem { file: File; role: string; url: string; assetId?: string }

@Component({ selector: 'app-root', standalone: true, imports: [CommonModule, FormsModule], templateUrl: './app.component.html' })
export class AppComponent {
  screen: Screen = 'landing'; project: Project | null = null; projects: Project[] = [];
  uploads: UploadItem[] = []; existingAssets: Asset[] = []; notes = ''; error = ''; busy = false; uploadProgress = ''; private intakeProjectId = '';
  profile: Profile = this.emptyProfile(); servicesText = '';
  site: Site = this.emptySite(); siteServices = ''; preview: SafeHtml | null = null;
  previewMode: 'desktop' | 'mobile' = 'desktop'; previewStatus = ''; previewError = '';
  photoUrls: Record<string,string> = {}; copiedLink = false;
  private savedSiteKey = ''; private previewRevision = 0;
  private previewTimer: ReturnType<typeof setTimeout> | null = null;
  private previewAbort: AbortController | null = null;
  editorTab: 'design' | 'leads' = 'design'; leads: Lead[] = [];
  authOpen = false; authMode: 'signup' | 'login' = 'signup'; authEmail = ''; authPassword = ''; authIntent: 'publish' | 'projects' | 'leads' = 'publish';
  publishOpen = false; slug = ''; private pollTimer: ReturnType<typeof setTimeout> | null = null;
  readonly templates = [
    { id: 'home-service-bold', name: 'Bold', family: 'HOME SERVICE' },
    { id: 'home-service-premium', name: 'Premium', family: 'HOME SERVICE' },
    { id: 'professional-modern', name: 'Modern', family: 'PROFESSIONAL' },
    { id: 'professional-minimal', name: 'Minimal', family: 'PROFESSIONAL' },
    { id: 'beauty-editorial', name: 'Editorial', family: 'BEAUTY' },
    { id: 'beauty-clean', name: 'Clean', family: 'BEAUTY' }
  ];
  readonly colors = ['#254b3d', '#343b6b', '#783f40', '#554636', '#203e58', '#3c3a36'];
  constructor(private cdr: ChangeDetectorRef, private sanitizer: DomSanitizer) {}
  get projectId(): string { return this.project?.id || sessionStorage.getItem('capturaProject') || ''; }
  get token(): string { return sessionStorage.getItem('capturaSession') || ''; }
  get hasDraft(): boolean { return !!sessionStorage.getItem('capturaProject'); }
  get designDirty(): boolean { return !!this.savedSiteKey && this.siteKey(this.currentSite()) !== this.savedSiteKey; }
  get publicUrl(): string { return this.project?.slug ? `${window.location.origin}/s/${encodeURIComponent(this.project.slug)}` : ''; }
  get isLocalSite(): boolean { return ['localhost','127.0.0.1','::1'].includes(window.location.hostname); }
  private emptyProfile(): Profile { return {name:'', industry:'', phone:'', email:'', location:'', services:[], description:'', evidence:{}, conflicts:[]}; }
  private emptySite(): Site { return {templateId:'home-service-bold', primaryColor:'#254b3d', headline:'', subheadline:'', about:'', cta:'Get in touch', services:[], imageIds:[], logoId:null}; }
  private headers(json = true): HeadersInit {
    const headers: Record<string,string> = {};
    if (json) headers['Content-Type'] = 'application/json';
    const draft = sessionStorage.getItem('capturaDraft') || '';
    if (draft) headers['X-Project-Token'] = draft;
    if (this.token) headers['Authorization'] = `Bearer ${this.token}`;
    return headers;
  }
  private async request<T>(path: string, method = 'GET', body?: unknown, json = true): Promise<T> {
    const response = await fetch(path, {method, headers:this.headers(json), body: body === undefined ? undefined : json ? JSON.stringify(body) : body as BodyInit});
    if (!response.ok) { let message = 'Something went wrong. Please try again.'; try { message = (await response.json()).error || message; } catch {} throw new Error(message); }
    return response.json() as Promise<T>;
  }
  private refresh() { this.cdr.markForCheck(); }
  private fail(e: unknown) { this.error = e instanceof Error ? e.message : 'Something went wrong. Please try again.'; this.busy = false; this.refresh(); }
  start() { this.uploads.forEach(item=>URL.revokeObjectURL(item.url)); this.uploads=[]; this.existingAssets=[]; this.notes=''; this.project=null; this.intakeProjectId=''; this.error=''; this.screen='intake'; window.scrollTo(0,0); }
  async backHome() {
    if(this.busy) return;
    if(this.screen==='editor' && this.designDirty) {
      this.busy=true; this.error='';
      try { await this.persistSite(); if(this.designDirty) throw new Error('Your latest edits changed while saving. Please try again.'); }
      catch(e) { this.fail(e); return; }
      this.busy=false;
    }
    if(this.pollTimer) clearTimeout(this.pollTimer); this.cancelPreview(); this.screen='landing'; this.error=''; this.refresh(); window.scrollTo(0,0);
  }
  addFiles(files: FileList | null) {
    if (!files) return;
    for (const file of Array.from(files)) {
      if (this.uploads.length + this.existingAssets.length >= 10) { this.error='You can add up to 10 images.'; break; }
      if (!['image/jpeg','image/png','image/webp'].includes(file.type) || file.size > 8*1024*1024) { this.error='Use JPG, PNG, or WebP images under 8 MB each.'; continue; }
      this.uploads.push({file, role:'DOCUMENT', url:URL.createObjectURL(file)});
    }
    this.refresh();
  }
  dropped(event: DragEvent) { event.preventDefault(); this.addFiles(event.dataTransfer?.files || null); }
  async removeUpload(index: number) {
    const item=this.uploads[index];
    try { if(item.assetId && !this.existingAssets.some(a=>a.id===item.assetId) && !this.uploads.some((other,i)=>i!==index && other.assetId===item.assetId)) await this.request(`/api/projects/${this.intakeProjectId}/assets/${item.assetId}`,'DELETE'); URL.revokeObjectURL(item.url); this.uploads.splice(index,1); this.refresh(); }
    catch(e) { this.fail(e); }
  }
  async removeExisting(asset: Asset) { try { await this.request(`/api/projects/${this.intakeProjectId}/assets/${asset.id}`,'DELETE'); this.existingAssets=this.existingAssets.filter(a=>a.id!==asset.id); this.refresh(); } catch(e) { this.fail(e); } }
  async begin() {
    if (!this.notes.trim() && !this.uploads.length && !this.existingAssets.length) { this.error='Add a few notes or at least one image to get started.'; return; }
    this.busy=true; this.error=''; this.uploadProgress='Preparing your project';
    try {
      if(!this.intakeProjectId) {
        const created = await this.request<{id:string;draftToken:string;project:Project}>('/api/projects','POST',{notes:this.notes});
        sessionStorage.setItem('capturaProject',created.id); sessionStorage.setItem('capturaDraft',created.draftToken); this.project=created.project; this.intakeProjectId=created.id;
      }
      for (let i=0; i<this.uploads.length; i++) {
        const upload=this.uploads[i]; if(upload.assetId) continue; this.uploadProgress=`Adding material ${i+1} of ${this.uploads.length}`; this.refresh();
        const data = new FormData(); data.append('file',upload.file); data.append('role',upload.role);
        const asset=await this.request<Asset>(`/api/projects/${this.intakeProjectId}/assets`,'POST',data,false); upload.assetId=asset.id;
      }
      this.project=await this.request<Project>(`/api/projects/${this.intakeProjectId}/analyze`,'POST',{notes:this.notes});
      this.screen='analyzing'; this.busy=false; this.refresh(); this.poll(); window.scrollTo(0,0);
    } catch(e) { this.fail(e); }
  }
  private async poll() {
    if(this.screen!=='analyzing') return;
    try {
      const p=await this.request<Project>(`/api/projects/${this.projectId}`); if(this.screen!=='analyzing') return; this.project=p;
      if (p.state==='READY_FOR_CONFIRMATION') { this.prepareConfirm(); this.screen='confirm'; this.refresh(); return; }
      if (p.state==='FAILED') { this.error='Analysis stopped. Please try again.'; this.screen='intake'; this.refresh(); return; }
      this.refresh(); this.pollTimer=setTimeout(()=>this.poll(),1500);
    } catch(e) { this.fail(e); }
  }
  private prepareConfirm() { this.profile=structuredClone(this.project?.profile || this.emptyProfile()); this.servicesText=this.profile.services.join('\n'); }
  chooseConflict(field: string, value: string) {
    if (field === 'name' || field === 'phone' || field === 'email' || field === 'industry' || field === 'location') this.profile[field]=value;
  }
  async confirm() {
    this.busy=true; this.error=''; this.profile.services=this.lines(this.servicesText);
    try { this.project=await this.request<Project>(`/api/projects/${this.projectId}/confirm`,'POST',this.profile); this.prepareEditor(); this.screen='editor'; await this.loadPreview(); this.busy=false; this.refresh(); window.scrollTo(0,0); }
    catch(e) { this.fail(e); }
  }
  private prepareEditor() {
    this.cancelPreview(); this.clearPhotoUrls();
    this.site=structuredClone(this.project?.site || this.emptySite()); this.siteServices=this.site.services.join('\n');
    this.savedSiteKey=this.siteKey(this.site); this.slug=this.project?.slug || this.slugify(this.project?.profile.name || '');
    this.editorTab='design'; this.previewStatus=''; this.previewError=''; this.copiedLink=false; void this.loadPhotoPreviews();
  }
  private currentSite(): Site { return {...this.site, services:this.lines(this.siteServices), imageIds:[...this.site.imageIds]}; }
  private siteKey(site: Site): string { return JSON.stringify(site); }
  private cancelPreview() { this.previewRevision++; if(this.previewTimer) clearTimeout(this.previewTimer); this.previewTimer=null; this.previewAbort?.abort(); this.previewAbort=null; }
  async loadPreview() {
    const response=await fetch(`/api/projects/${this.projectId}/preview`,{headers:this.headers(false)});
    if (!response.ok) throw new Error('Could not load your preview.');
    this.preview=this.sanitizer.bypassSecurityTrustHtml(await response.text()); this.previewStatus='Preview up to date'; this.previewError=''; this.refresh();
  }
  onDesignChange() {
    this.cancelPreview(); const revision=this.previewRevision, projectId=this.projectId, site=this.currentSite();
    this.previewStatus='Updating preview…'; this.previewError='';
    this.previewTimer=setTimeout(async () => {
      const controller=new AbortController(); this.previewAbort=controller;
      try {
        const response=await fetch(`/api/projects/${projectId}/preview`,{method:'POST',headers:this.headers(),body:JSON.stringify(site),signal:controller.signal});
        if(!response.ok) { let message='Could not update your preview.'; try { message=(await response.json()).error || message; } catch {} throw new Error(message); }
        const html=await response.text();
        if(revision!==this.previewRevision || this.projectId!==projectId || this.screen!=='editor') return;
        this.preview=this.sanitizer.bypassSecurityTrustHtml(html); this.previewStatus='Preview up to date'; this.previewError='';
      } catch(e) {
        if(controller.signal.aborted || revision!==this.previewRevision) return;
        this.previewStatus='Preview needs attention'; this.previewError=e instanceof Error ? e.message : 'Could not update your preview.';
      } finally { if(revision===this.previewRevision) this.refresh(); }
    },350);
  }
  private async persistSite() {
    if(!this.designDirty) return;
    const submitted=this.currentSite(), submittedKey=this.siteKey(submitted);
    const saved=await this.request<Project>(`/api/projects/${this.projectId}/site`,'PUT',submitted);
    this.project=saved; this.savedSiteKey=this.siteKey(saved.site);
    if(this.siteKey(this.currentSite())===submittedKey) { this.site=structuredClone(saved.site); this.siteServices=this.site.services.join('\n'); }
  }
  async saveSite() {
    this.busy=true; this.error='';
    try { await this.persistSite(); if(this.designDirty) throw new Error('Your latest edits changed while saving. Please save again.'); this.busy=false; this.refresh(); }
    catch(e) { this.fail(e); }
  }
  toggleImage(id: string) {
    if(!this.site.imageIds.includes(id) && this.site.imageIds.length>=6) { this.error='Choose up to 6 photos for your site.'; return; }
    this.error=''; this.site.imageIds=this.site.imageIds.includes(id)?this.site.imageIds.filter(x=>x!==id):[...this.site.imageIds,id]; this.onDesignChange();
  }
  setCover(id: string) { if(this.site.imageIds.includes(id)) { this.site.imageIds=[id,...this.site.imageIds.filter(x=>x!==id)]; this.onDesignChange(); } }
  chooseTemplate(id: string) { this.site.templateId=id; this.onDesignChange(); }
  chooseColor(color: string) { this.site.primaryColor=color; this.onDesignChange(); }
  get photos(): Asset[] { return (this.project?.assets || []).filter(a=>a.role==='PHOTO'); }
  get logos(): Asset[] { return (this.project?.assets || []).filter(a=>a.role==='LOGO'); }
  private clearPhotoUrls() { Object.values(this.photoUrls).forEach(url=>URL.revokeObjectURL(url)); this.photoUrls={}; }
  private async loadPhotoPreviews() {
    const id=this.projectId;
    await Promise.all([...this.photos,...this.logos].filter(photo=>!this.photoUrls[photo.id]).map(async photo => {
      try {
        const response=await fetch(`/api/projects/${id}/assets/${photo.id}/content`,{headers:this.headers(false)});
        if(!response.ok) return; const url=URL.createObjectURL(await response.blob());
        if(this.projectId!==id || this.screen!=='editor') { URL.revokeObjectURL(url); return; }
        this.photoUrls={...this.photoUrls,[photo.id]:url}; this.refresh();
      } catch { /* File names remain available if a thumbnail cannot be loaded. */ }
    }));
  }
  async addSiteAssets(files: FileList | null, role: 'PHOTO' | 'LOGO') {
    if(!files || !this.project || this.busy) return;
    this.busy=true; this.error='';
    try {
      for(const file of Array.from(files)) {
        if(role==='PHOTO' && this.site.imageIds.length>=6) throw new Error('Choose up to 6 photos for your site.');
        if(!['image/jpeg','image/png','image/webp'].includes(file.type) || file.size>8*1024*1024) throw new Error('Use JPG, PNG, or WebP photos under 8 MB each.');
        const data=new FormData(); data.append('file',file); data.append('role',role);
        const result=await this.request<{asset:Asset;project:Project}>(`/api/projects/${this.projectId}/site-assets`,'POST',data,false);
        this.project=result.project;
        if(role==='LOGO') this.site.logoId=result.asset.id;
        else if(!this.site.imageIds.includes(result.asset.id)) this.site.imageIds=[...this.site.imageIds,result.asset.id];
        void this.loadPhotoPreviews(); this.onDesignChange();
      }
      this.busy=false; this.refresh();
    } catch(e) { this.fail(e); }
  }
  async editDetails() {
    if(this.busy) return; this.busy=true; this.error='';
    try { await this.persistSite(); if(this.designDirty) throw new Error('Your latest edits changed while saving. Please try again.'); this.cancelPreview(); this.prepareConfirm(); this.screen='confirm'; this.busy=false; this.refresh(); window.scrollTo(0,0); }
    catch(e) { this.fail(e); }
  }
  showAuth(intent: 'publish'|'projects'|'leads') { this.authIntent=intent; this.authMode=intent==='projects'?'login':'signup'; this.authOpen=true; this.error=''; }
  async authenticate() {
    this.busy=true; this.error='';
    try {
      const result=await this.request<{token:string}>(`/api/auth/${this.authMode}`,'POST',{email:this.authEmail,password:this.authPassword});
      sessionStorage.setItem('capturaSession',result.token); this.authPassword=''; this.authOpen=false;
      if (this.authIntent!=='projects' && this.projectId) {
        this.project=await this.request<Project>(`/api/projects/${this.projectId}/claim`,'POST',{});
        if(this.authIntent==='publish') this.publishOpen=true;
        else { this.editorTab='leads'; this.leads=await this.request<Lead[]>(`/api/projects/${this.projectId}/leads`); }
      } else await this.loadProjects();
      this.busy=false; this.refresh();
    } catch(e) { this.fail(e); }
  }
  async openPublish() {
    if(this.busy) return; this.busy=true; this.error='';
    try {
      await this.persistSite(); if(this.designDirty) throw new Error('Your latest edits changed while saving. Please try again.');
      if (!this.token) this.showAuth('publish');
      else { this.project=await this.request<Project>(`/api/projects/${this.projectId}/claim`,'POST',{}); this.publishOpen=true; }
      this.busy=false; this.refresh();
    }
    catch(e) { this.fail(e); }
  }
  async publish() {
    this.busy=true; this.error='';
    try { await this.persistSite(); if(this.designDirty) throw new Error('Your latest edits changed while saving. Please try again.'); this.project=await this.request<Project>(`/api/projects/${this.projectId}/publish`,'POST',{slug:this.slug}); this.publishOpen=false; this.busy=false; this.refresh(); }
    catch(e) { this.fail(e); }
  }
  async copyPublicUrl() {
    try { await navigator.clipboard.writeText(this.publicUrl); this.copiedLink=true; this.refresh(); setTimeout(()=>{this.copiedLink=false;this.refresh();},2500); }
    catch { this.error='Select the site address below to copy it.'; this.refresh(); }
  }
  async unpublish() { this.busy=true; this.error=''; try { this.project=await this.request<Project>(`/api/projects/${this.projectId}/unpublish`,'POST',{}); this.busy=false; this.refresh(); } catch(e) { this.fail(e); } }
  async openProjects() {
    if(this.busy) return; this.busy=true; this.error='';
    try {
      if(this.screen==='editor' && this.designDirty) { await this.persistSite(); if(this.designDirty) throw new Error('Your latest edits changed while saving. Please try again.'); }
      if(!this.token) this.showAuth('projects'); else { this.cancelPreview(); await this.loadProjects(); }
      this.busy=false; this.refresh();
    } catch(e) { this.fail(e); }
  }
  async resumeDraft() { try { const p=await this.request<Project>(`/api/projects/${sessionStorage.getItem('capturaProject')}`); await this.openProject(p); } catch(e) { this.fail(e); } }
  private async loadProjects() { this.projects=await this.request<Project[]>('/api/projects'); this.screen='projects'; this.refresh(); }
  async openProject(project: Project) {
    this.project=project; sessionStorage.setItem('capturaProject',project.id); this.error='';
    if(project.state==='READY_FOR_CONFIRMATION') { this.prepareConfirm(); this.screen='confirm'; }
    else if(project.state==='READY_FOR_REVIEW' || project.state==='PUBLISHED') { this.prepareEditor(); this.screen='editor'; await this.loadPreview(); }
    else if(['QUEUED','ANALYZING_INPUTS','BUILDING_BUSINESS_PROFILE'].includes(project.state)) { this.screen='analyzing'; this.poll(); }
    else { this.notes=project.notes || ''; this.uploads=[]; this.existingAssets=project.assets; this.intakeProjectId=project.id; this.screen='intake'; }
    this.refresh();
  }
  async openLeads() {
    this.editorTab='leads'; this.error='';
    if(!this.token) { this.showAuth('leads'); return; }
    try {
      if(!this.project?.owned) this.project=await this.request<Project>(`/api/projects/${this.projectId}/claim`,'POST',{});
      this.leads=await this.request<Lead[]>(`/api/projects/${this.projectId}/leads`); this.refresh();
    } catch(e) { this.fail(e); }
  }
  async setLeadStatus(lead: Lead, status: string) { try { this.leads=await this.request<Lead[]>(`/api/projects/${this.projectId}/leads/${lead.id}`,'PATCH',{status}); this.refresh(); } catch(e) { this.fail(e); } }
  async signOut() {
    if(this.busy) return; this.busy=true; this.error='';
    try {
      if(this.screen==='editor' && this.designDirty) { await this.persistSite(); if(this.designDirty) throw new Error('Your latest edits changed while saving. Please try again.'); }
      await this.request('/api/auth/logout','POST',{}); sessionStorage.removeItem('capturaSession');
      if(this.project?.owned) { sessionStorage.removeItem('capturaProject'); sessionStorage.removeItem('capturaDraft'); }
      this.cancelPreview(); this.clearPhotoUrls(); this.project=null; this.screen='landing'; this.busy=false; this.refresh();
    } catch(e) { this.fail(e); }
  }
  get phaseLabel(): string {
    switch(this.project?.state) { case 'ANALYZING_INPUTS': return 'Reading your materials'; case 'BUILDING_BUSINESS_PROFILE': return 'Putting the pieces together'; default: return 'Getting everything ready'; }
  }
  private lines(value: string): string[] { return value.split(/\n|,/).map(x=>x.trim()).filter(Boolean); }
  private slugify(value: string): string { return value.toLowerCase().replace(/[^a-z0-9]+/g,'-').replace(/^-+|-+$/g,'').slice(0,80); }
}
