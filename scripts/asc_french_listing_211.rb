#!/usr/bin/env ruby
require 'json'
require 'openssl'
require 'base64'
require 'net/http'
require 'uri'
APP='6817341039'
LOCALE='fr-FR'
VERSION='2.11'
BUILD='17'
def b64(s); Base64.urlsafe_encode64(s,padding:false); end
def jwt
  now=Time.now.to_i
  msg=[b64(JSON.generate(alg:'ES256',kid:ENV.fetch('APPSTORE_KEY_ID'),typ:'JWT')),b64(JSON.generate(iss:ENV.fetch('APPSTORE_ISSUER_ID'),aud:'appstoreconnect-v1',iat:now,exp:now+1000))].join('.')
  parts=OpenSSL::ASN1.decode(OpenSSL::PKey.read(File.read(ENV.fetch('APPSTORE_KEY_PATH'))).sign(OpenSSL::Digest.new('SHA256'),msg)).value
  msg+'.'+b64(parts.map{|x|x.value.to_s(2).rjust(32,"\x00")}.join)
end
def api(method,path,params={},body=nil)
  allowed = method==:get || (method==:post && %w[/v1/appStoreVersions /v1/appInfoLocalizations /v1/appStoreVersionLocalizations].include?(path)) || (method==:patch && path.match?(%r{\A/v1/(appInfoLocalizations|appStoreVersionLocalizations)/[^/]+\z|\A/v1/appStoreVersions/[^/]+/relationships/build\z}))
  raise 'Unexpected write route' unless allowed
  uri=URI('https://api.appstoreconnect.apple.com'+path)
  uri.query=URI.encode_www_form(params) unless params.empty?
  req={get:Net::HTTP::Get,post:Net::HTTP::Post,patch:Net::HTTP::Patch}.fetch(method).new(uri)
  req['Authorization']="Bearer #{jwt}"
  if body; req['Content-Type']='application/json';req.body=JSON.generate(body);end
  res=Net::HTTP.start(uri.host,uri.port,use_ssl:true,open_timeout:20,read_timeout:40){|http|http.request(req)}
  data=res.body.to_s.empty? ? {} : JSON.parse(res.body)
  raise "#{method} #{path} HTTP #{res.code}: #{data.fetch('errors',[]).map{|e|[e['code'],e['detail']].join(': ')}.join('; ')}" unless (200..299).cover?(res.code.to_i)
  data
end
def list(path,params={}); api(:get,path,{'limit'=>200}.merge(params)).fetch('data'); end
def attrs(r); r.fetch('attributes'); end
def relate(type,id); {data:{type:type,id:id}}; end
def locale(rows,code); rows.find{|r|attrs(r)['locale']==code}; end
def upsert(rows,type,parent,parent_id,wanted)
  existing=locale(rows,LOCALE)
  if existing
    id=existing.fetch('id')
    delta=wanted.reject{|k,v|attrs(existing)[k.to_s]==v}
    api(:patch,"/v1/#{type}/#{id}",{},{data:{type:type,id:id,attributes:delta}}) unless delta.empty?
  else
    id=api(:post,"/v1/#{type}",{},{data:{type:type,attributes:wanted.merge(locale:LOCALE),relationships:{parent=>relate(parent=='appInfo' ? 'appInfos' : 'appStoreVersions',parent_id)}}}).fetch('data').fetch('id')
  end
  check=attrs(api(:get,"/v1/#{type}/#{id}").fetch('data'))
  wanted.each{|k,v|raise "Readback mismatch #{type}.#{k}" unless check[k.to_s]==v}
  puts "VERIFIED #{type} #{LOCALE}: #{id}"
  id
end
app=api(:get,"/v1/apps/#{APP}").fetch('data')
raise 'Wrong app' unless attrs(app)['bundleId']=='com.randis2288.dartscorepro'
primary=attrs(app)['primaryLocale']
versions=list("/v1/apps/#{APP}/appStoreVersions",{'filter[platform]'=>'IOS','limit'=>100})
base=versions.find{|v|attrs(v)['versionString']=='2.10'}
raise 'Missing baseline 2.10' unless base
draft=versions.find{|v|attrs(v)['versionString']==VERSION}
editable=%w[PREPARE_FOR_SUBMISSION DEVELOPER_REJECTED REJECTED METADATA_REJECTED INVALID_BINARY]
if draft
  raise '2.11 not editable' unless editable.include?(attrs(draft)['appStoreState'])
else
  raise 'Another version in progress' if versions.any?{|v|editable.include?(attrs(v)['appStoreState'])}
  draft=api(:post,'/v1/appStoreVersions',{},{data:{type:'appStoreVersions',attributes:{platform:'IOS',versionString:VERSION,releaseType:'MANUAL'},relationships:{app:relate('apps',APP)}}}).fetch('data')
end
vid=draft.fetch('id')
puts "Draft #{VERSION}: #{vid} (#{attrs(draft)['appStoreState']})"
old=list("/v1/appStoreVersions/#{base.fetch('id')}/appStoreVersionLocalizations")
current=list("/v1/appStoreVersions/#{vid}/appStoreVersionLocalizations")
old_codes=old.map{|r|attrs(r)['locale']}
current_codes=current.map{|r|attrs(r)['locale']}
raise "Missing inherited locales: #{old_codes-current_codes}" unless (old_codes-current_codes).empty?
source=attrs(locale(current,primary)||locale(old,primary)||raise('No primary localization'))
infos=list("/v1/apps/#{APP}/appInfos",{'limit'=>100})
puts "App info states: #{infos.map{|r|[r['id'],attrs(r)['appStoreState']]}.to_json}"
info=infos.select{|r|editable.include?(attrs(r)['appStoreState'])}
raise 'Expected exactly one editable app info' unless info.size==1
iid=info.first.fetch('id')
info_rows=list("/v1/appInfos/#{iid}/appInfoLocalizations")
info_src=attrs(locale(info_rows,primary)||raise('No primary app info'))
raise 'Missing existing privacy/support URLs' if info_src['privacyPolicyUrl'].to_s.empty? || source['supportUrl'].to_s.empty?
name='Fléchettes : DartScore Pro'
subtitle='Compteur X01, Cricket, équipes'
keywords='darts,501,301,scoreur,pointage,entraînement,statistiques,double,partie,jeu,checkout'
desc=<<~FR.strip
  Gardez le score de vos parties de fléchettes avec DartScore Pro. Que vous jouiez seul, entre amis ou en équipe, concentrez-vous sur vos lancers : l’application s’occupe des calculs.

  MODES DE JEU
  • X01 : de 101 à 901, avec options Double Out et Triple Out, manches et sets.
  • Cricket : fermez vos cibles et suivez les points.
  • Tour de l’horloge : entraînez votre précision.
  • Roulette et Roulette Double : relevez des défis et travaillez vos doubles.

  POUR JOUER ET PROGRESSER
  • Saisie des scores par fléchette ou par total du tour en X01.
  • Suggestions de finition, annonces vocales et annulation du dernier lancer.
  • Parties en équipe ou contre un robot à trois niveaux de difficulté.
  • Statistiques et historique des parties pour suivre vos performances.
  • Interface disponible en huit langues, dont le français.

  DartScore Pro est gratuit avec publicités. L’achat unique de Premium permet de jouer sans publicité, de personnaliser l’apparence et d’enregistrer vos parties manuellement.
FR
promo='Entraînez-vous, défiez vos amis et suivez chaque score de fléchettes. DartScore Pro est désormais disponible en français !'
whats='Nouveau : DartScore Pro est désormais disponible en français, avec interface, statistiques, règles et annonces vocales localisées.'
raise 'Metadata limits' unless name.length<=30 && subtitle.length<=30 && keywords.bytesize<=100 && promo.length<=170 && desc.length<=4000
info_attrs={name:name,subtitle:subtitle,privacyPolicyUrl:info_src['privacyPolicyUrl']}
info_attrs[:privacyChoicesUrl]=info_src['privacyChoicesUrl'] unless info_src['privacyChoicesUrl'].to_s.empty?
loc_attrs={description:desc,keywords:keywords,promotionalText:promo,whatsNew:whats,supportUrl:source['supportUrl']}
loc_attrs[:marketingUrl]=source['marketingUrl'] unless source['marketingUrl'].to_s.empty?
info_loc=upsert(info_rows,'appInfoLocalizations','appInfo',iid,info_attrs)
current=list("/v1/appStoreVersions/#{vid}/appStoreVersionLocalizations")
version_loc=upsert(current,'appStoreVersionLocalizations','appStoreVersion',vid,loc_attrs)
# Assign only the exact processed build, never overwrite a different selection.
data=api(:get,'/v1/builds',{'filter[app]'=>APP,'filter[version]'=>BUILD,'include'=>'preReleaseVersion','limit'=>200})
b=data.fetch('data').find{|r|attrs(r)['version'].to_s==BUILD && data.fetch('included',[]).any?{|p|p['id']==r.dig('relationships','preReleaseVersion','data','id') && attrs(p)['version']==VERSION}}
state=b && attrs(b)['processingState']
puts "BUILD_PROCESSING=#{state||'NOT_LISTED'}"
if state=='VALID'
  rel=api(:get,"/v1/appStoreVersions/#{vid}/relationships/build")['data']
  raise 'Different build already selected' if rel && rel['id']!=b['id']
  api(:patch,"/v1/appStoreVersions/#{vid}/relationships/build",{},{data:{type:'builds',id:b['id']}}) unless rel
  raise 'Build readback mismatch' unless api(:get,"/v1/appStoreVersions/#{vid}/relationships/build").dig('data','id')==b['id']
  puts "BUILD_ATTACHED=#{BUILD}"
end
final_codes=list("/v1/appStoreVersions/#{vid}/appStoreVersionLocalizations").map{|r|attrs(r)['locale']}
raise 'Existing version locales lost' unless (old_codes-final_codes).empty?
puts JSON.generate(versionId:vid,infoLocalizationId:info_loc,versionLocalizationId:version_loc,locales:final_codes,buildState:state,submitted:false)
