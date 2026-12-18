<?xml version="1.0" encoding="UTF-8"?>
<!--
  Turns config/connectors/repository-connector.json ($connector, a URL) into
  repository-connector.xml, which the plugin reads at runtime:

    <repositoryConnector source="http://127.0.0.1:8000/">
       <header name="Authorization" value="..."/>
       <header name="Accept" value="application/json"/>
       <sync elementType="ApplicationComponent" sourceType="kind=component," sourceFilter="metadata.name=%element.name%"/>
       <sync elementType="ApplicationInterface" sourceType="kind=API," sourceFilter="metadata.cleanName=%element.name%"
             differentiator="metadata.name">
          <property attribute="swagger" path="items.metadata.spec.definition" sync="false"/>
          <property attribute="Owner" path="items.spec.owner" sync="true"/>
       </sync>
    </repositoryConnector>

  The JSON file:
    {
      "sourceConfig": { "source": "<base URL>", "<header name>": "<header value>", ... },
      "sync": [ { "elementType": "application-component", "sourceType": "...", "sourceFilter": "...",
                  "displayName": "Components by name", "itemName": "metadata.name",
                  "differentiator": "metadata.name",
                  "properties": [ { "attribute": "swagger", "path": "items.metadata.spec.definition" },
                                  { "attribute": "Owner", "path": "items.spec.owner", "sync": true } ] } ]
    }

  "displayName" is optional: the entry's name in the Search repository list (by default
  its element type and filter, e.g. "application-component: kind=component,metadata.name=%element.name%").

  "itemName" is optional: in Search repository, where the name of each result is found
  inside it (names separated by dots), "metadata.name" by default.

  "differentiator" is optional: when the answer holds a list of items (e.g. "items": [...]),
  the path, inside each item, of the value that tells them apart (names separated by dots).
  When several items come back, the user is asked which one to use, by that value.

  "properties" is optional (it was called "paths" before 1.38.0): where each attribute is
  found in the response JSON, as names separated by dots. Where the response has a list,
  the path is read from within the item used. The attribute "swagger" is used by Import
  Swagger on application interfaces. With "sync": true (false by default), Sync writes the
  value onto the element as a property named after the attribute.
  A name written key_value in a path keeps only the objects whose key has that value:
  metadata.relations.type_apiProvided.target reads the target of the relations whose
  "type" is "apiProvided" (a name the object really has is always read as a name).
  "match" is optional on a property: a regular expression (Java syntax) applied to each
  value found. Only the matched part is kept, or the part in its first brackets when it has
  some: "[^/]+$" turns "group:something/default/value" into "value". Values it doesn't
  match are left out.

  "authentication" in sourceConfig is optional: "none" (the default) or "windows". With
  "windows", every call signs in with the Windows user when the server asks for it
  (WWW-Authenticate: Negotiate, with Kerberos, or NTLM for intranet hosts), and an
  "Authorization" entry is not sent (the sign-in replaces it).

  Every other sourceConfig entry than "source", "authentication", "catalogPath" and
  "refProperty" is sent as an HTTP header.

  The source is a Backstage: "catalogPath" in sourceConfig (default "api/catalog/") is its
  catalog API after the source, and its catalog pages open at source + catalog/... (Backstage
  catalog..., Load from Backstage, Open in Backstage). "refProperty" (default "catalogRef")
  is the element property that ties an element to its catalog entity, e.g.
  catalogRef = component:default/crm. "lifecycleStatus" (optional) gives the status an
  imported API gets from its lifecycle, e.g. { "candidate": "New" }: each status must be one
  of model/set-values/status.json's; lifecycles ignore case, spaces, - and _. Written as
  <catalog catalogPath refProperty><status lifecycle value/>...</catalog>.
  Keys are in camelCase; header names too (authorization, accept, contentType are sent as
  Authorization, Accept, Content-Type).
  elementType is an Archi element name in PascalCase (ApplicationComponent) or
  kebab-case (application-component), or a group such as $ApplicationElements$.

  The input document is ignored. XSLT 3.0: run by Saxon-HE at build time (see pom.xml).
-->
<xsl:stylesheet version="3.0"
      xmlns:xsl="http://www.w3.org/1999/XSL/Transform"
      xmlns:xs="http://www.w3.org/2001/XMLSchema"
      xmlns:err="http://www.w3.org/2005/xqt-errors"
      xmlns:map="http://www.w3.org/2005/xpath-functions/map"
      exclude-result-prefixes="#all"
      xmlns:cfg="urn:pixlabs:archi-enterprise-toolkit:config">

   <!-- config-error and config-note: how the build stops on, or notes, a configuration problem -->
   <xsl:include href="errors.xsl"/>
   <xsl:output method="xml" encoding="UTF-8" indent="yes"/>

   <!-- $groups and $allElements: Archi's element names -->
   <xsl:include href="archi-elements.xsl"/>

   <xsl:param name="connector" as="xs:string" required="yes"/>
   <!-- config/model/set-values/status.json (a URL): the statuses lifecycleStatus may give -->
   <xsl:param name="statusFile" as="xs:string" required="yes"/>

   <xsl:variable name="types" select="($allElements, 'Grouping', 'Junction')"/>

   <xsl:template match="/">
      <xsl:variable name="config" select="cfg:json($connector)"/>
      <xsl:if test="not($config instance of map(*))
                    or not($config?sourceConfig instance of map(*))
                    or not($config?sync instance of array(*))">
         <xsl:call-template name="config-error"><xsl:with-param name="text">repository-connector.json: the file must be an object with a "sourceConfig" object and a "sync" array.</xsl:with-param></xsl:call-template>
      </xsl:if>
      <xsl:variable name="sourceConfig" select="$config?sourceConfig"/>
      <xsl:variable name="source" select="normalize-space(string($sourceConfig?source))"/>
      <xsl:if test="not(matches($source, '^https?://[^/:\s]+(:[0-9]+)?(/.*)?$'))">
         <xsl:call-template name="config-error"><xsl:with-param name="text">repository-connector.json: sourceConfig "source" must be an http(s) URL such as http://127.0.0.1:8000/, not "<xsl:value-of select="$source"/>".</xsl:with-param></xsl:call-template>
      </xsl:if>

      <xsl:variable name="authentication" select="if (exists($sourceConfig?authentication)) then $sourceConfig?authentication else 'none'"/>
      <xsl:if test="not($authentication instance of xs:string) or not($authentication = ('none', 'windows'))">
         <xsl:call-template name="config-error"><xsl:with-param name="text">repository-connector.json: sourceConfig "authentication" must be "none" or "windows" (Windows sign-in: Negotiate, with Kerberos or NTLM), not "<xsl:value-of select="$authentication"/>".</xsl:with-param></xsl:call-template>
      </xsl:if>

      <xsl:if test="exists($config?backstage)">
         <xsl:call-template name="config-error"><xsl:with-param name="text">repository-connector.json: the "backstage" section is gone (1.80.0): put "catalogPath" and "refProperty" in sourceConfig; "webUrl" is now the "source" (the catalog pages open at source + catalog/...).</xsl:with-param></xsl:call-template>
      </xsl:if>
      <xsl:for-each select="('catalogPath', 'refProperty')">
         <xsl:if test="exists($sourceConfig(.)) and not($sourceConfig(.) instance of xs:string)">
            <xsl:call-template name="config-error"><xsl:with-param name="text">repository-connector.json: sourceConfig "<xsl:value-of select="."/>" must be text.</xsl:with-param></xsl:call-template>
         </xsl:if>
      </xsl:for-each>
      <xsl:variable name="catalogPath" select="if (exists($sourceConfig?catalogPath)) then normalize-space($sourceConfig?catalogPath) else 'api/catalog/'"/>
      <xsl:variable name="refProperty" select="if (exists($sourceConfig?refProperty)) then normalize-space($sourceConfig?refProperty) else 'catalogRef'"/>
      <xsl:if test="matches($catalogPath, '^[a-zA-Z]+:') or contains($catalogPath, ' ')">
         <xsl:call-template name="config-error"><xsl:with-param name="text">repository-connector.json: sourceConfig "catalogPath" is the path of the catalog API after the source (e.g. api/catalog/), not "<xsl:value-of select="$catalogPath"/>".</xsl:with-param></xsl:call-template>
      </xsl:if>
      <xsl:if test="$refProperty = ''">
         <xsl:call-template name="config-error"><xsl:with-param name="text">repository-connector.json: sourceConfig "refProperty" can't be empty.</xsl:with-param></xsl:call-template>
      </xsl:if>
      <!-- lifecycleStatus: an API's lifecycle -> the status it gets on import, one of status.json's -->
      <xsl:variable name="lifecycleStatus" select="$sourceConfig?lifecycleStatus"/>
      <xsl:if test="exists($lifecycleStatus) and not($lifecycleStatus instance of map(*))">
         <xsl:call-template name="config-error"><xsl:with-param name="text">repository-connector.json: sourceConfig "lifecycleStatus" must be an object, e.g. { "candidate": "New", "decommissioned": "Deleted" }.</xsl:with-param></xsl:call-template>
      </xsl:if>
      <xsl:variable name="statuses" select="cfg:json($statusFile)?values?*?name ! string(.)"/>
      <xsl:variable name="lifecycles" as="element()*">
         <xsl:if test="exists($lifecycleStatus)">
            <xsl:for-each select="sort(map:keys($lifecycleStatus))">
               <xsl:variable name="lifecycle" select="lower-case(normalize-space(replace(., '[-_]', ' ')))"/>
               <xsl:variable name="value" select="$lifecycleStatus(current())"/>
               <xsl:variable name="status" select="$statuses[$value instance of xs:string and lower-case(.) = lower-case(normalize-space($value))][1]"/>
               <xsl:if test="$lifecycle = '' or empty($status)">
                  <xsl:call-template name="config-error"><xsl:with-param name="text">repository-connector.json: sourceConfig "lifecycleStatus" "<xsl:value-of select="."/>" must give one of the statuses of model/set-values/status.json (<xsl:value-of select="$statuses" separator=", "/>), not "<xsl:value-of select="$value"/>".</xsl:with-param></xsl:call-template>
               </xsl:if>
               <status lifecycle="{$lifecycle}" value="{$status}"/>
            </xsl:for-each>
         </xsl:if>
      </xsl:variable>
      <xsl:for-each select="$lifecycles">
         <xsl:if test="count($lifecycles[@lifecycle = current()/@lifecycle]) > 1 and . is $lifecycles[@lifecycle = current()/@lifecycle][1]">
            <xsl:call-template name="config-error"><xsl:with-param name="text">repository-connector.json: sourceConfig "lifecycleStatus" gives the lifecycle "<xsl:value-of select="@lifecycle"/>" twice (case, spaces, - and _ ignored).</xsl:with-param></xsl:call-template>
         </xsl:if>
      </xsl:for-each>

      <repositoryConnector source="{$source}" authentication="{$authentication}">
         <!-- every other sourceConfig entry is a header, written in camelCase: contentType -> Content-Type -->
         <xsl:for-each select="sort(map:keys($sourceConfig)[not(. = ('source', 'authentication', 'catalogPath', 'refProperty', 'lifecycleStatus'))])">
            <xsl:variable name="name" select="."/>
            <xsl:if test="not($sourceConfig($name) instance of xs:string) or not(matches($name, '^[A-Za-z0-9!#$%&amp;''*+.^_`|~-]+$'))">
               <xsl:call-template name="config-error"><xsl:with-param name="text">repository-connector.json: sourceConfig "<xsl:value-of select="$name"/>" must be a header name (in camelCase, e.g. contentType) with a text value.</xsl:with-param></xsl:call-template>
            </xsl:if>
            <xsl:variable name="header" select="string-join(for $part in tokenize(replace($name, '([a-z0-9])([A-Z])', '$1-$2'), '-')
                  return upper-case(substring($part, 1, 1)) || substring($part, 2), '-')"/>
            <header name="{$header}" value="{$sourceConfig($name)}"/>
         </xsl:for-each>
         <catalog catalogPath="{replace($catalogPath, '^/+', '') || (if ($catalogPath = '' or ends-with($catalogPath, '/')) then '' else '/')}"
               refProperty="{$refProperty}">
            <xsl:copy-of select="$lifecycles"/>
         </catalog>

         <xsl:for-each select="$config?sync?*">
            <xsl:variable name="i" select="position()"/>
            <xsl:if test="not(. instance of map(*))
                          or not(.?elementType instance of xs:string)
                          or not(.?sourceType instance of xs:string)
                          or not(.?sourceFilter instance of xs:string)">
               <xsl:call-template name="config-error"><xsl:with-param name="text">repository-connector.json: sync entry <xsl:value-of select="$i"/> needs "elementType", "sourceType" and "sourceFilter" (all text).</xsl:with-param></xsl:call-template>
            </xsl:if>
            <xsl:if test="count(tokenize(.?sourceFilter, '%', 'q')) mod 2 = 0">
               <xsl:call-template name="config-error"><xsl:with-param name="text">repository-connector.json: sync entry <xsl:value-of select="$i"/> has an unclosed % in sourceFilter "<xsl:value-of select=".?sourceFilter"/>".</xsl:with-param></xsl:call-template>
            </xsl:if>
            <xsl:variable name="raw" select="normalize-space(.?elementType)"/>
            <!-- application-component -> ApplicationComponent -->
            <xsl:variable name="pascal" select="string-join(for $part in tokenize($raw, '-') return upper-case(substring($part, 1, 1)) || substring($part, 2))"/>
            <xsl:variable name="group" select="if (starts-with($raw, '$')) then $raw else '$' || $pascal || '$'"/>
            <xsl:variable name="entry" select="."/>
            <xsl:variable name="resolved" as="xs:string*">
               <xsl:choose>
                  <xsl:when test="$pascal = $types"><xsl:sequence select="$pascal"/></xsl:when>
                  <xsl:when test="map:contains($groups, $group)"><xsl:sequence select="$groups($group)"/></xsl:when>
                  <xsl:otherwise>
                     <xsl:call-template name="config-error"><xsl:with-param name="text">repository-connector.json: sync entry <xsl:value-of select="$i"/> has unknown elementType "<xsl:value-of select="$raw"/>". Use an Archi element name such as application-component or ApplicationComponent, or a group such as $ApplicationElements$.</xsl:with-param></xsl:call-template>
                  </xsl:otherwise>
               </xsl:choose>
            </xsl:variable>
            <xsl:if test="exists($entry?paths)">
               <xsl:call-template name="config-error"><xsl:with-param name="text">repository-connector.json: sync entry <xsl:value-of select="$i"/>: "paths" is now called "properties". Rename it; each entry can also have "sync": true to write the value onto the element.</xsl:with-param></xsl:call-template>
            </xsl:if>
            <xsl:if test="exists($entry?properties) and not($entry?properties instance of array(*))">
               <xsl:call-template name="config-error"><xsl:with-param name="text">repository-connector.json: sync entry <xsl:value-of select="$i"/>: "properties" must be an array of { "attribute": ..., "path": ..., "sync": true or false }.</xsl:with-param></xsl:call-template>
            </xsl:if>
            <xsl:if test="exists($entry?differentiator) and (not($entry?differentiator instance of xs:string)
                          or not(matches(normalize-space($entry?differentiator), '^[^.\s]([^.]*[^.\s])?(\.[^.\s]([^.]*[^.\s])?)*$')))">
               <xsl:call-template name="config-error"><xsl:with-param name="text">repository-connector.json: sync entry <xsl:value-of select="$i"/>: "differentiator" must be names separated by dots, such as metadata.name.</xsl:with-param></xsl:call-template>
            </xsl:if>
            <xsl:if test="exists($entry?displayName) and (not($entry?displayName instance of xs:string) or normalize-space($entry?displayName) = '')">
               <xsl:call-template name="config-error"><xsl:with-param name="text">repository-connector.json: sync entry <xsl:value-of select="$i"/>: "displayName" must be some text.</xsl:with-param></xsl:call-template>
            </xsl:if>
            <xsl:if test="exists($entry?itemName) and (not($entry?itemName instance of xs:string)
                          or not(matches(normalize-space($entry?itemName), '^[^.\s]([^.]*[^.\s])?(\.[^.\s]([^.]*[^.\s])?)*$')))">
               <xsl:call-template name="config-error"><xsl:with-param name="text">repository-connector.json: sync entry <xsl:value-of select="$i"/>: "itemName" must be names separated by dots, such as metadata.name.</xsl:with-param></xsl:call-template>
            </xsl:if>
            <xsl:variable name="paths" select="if (exists($entry?properties)) then $entry?properties?* else ()"/>
            <xsl:for-each select="$paths">
               <xsl:variable name="n" select="position()"/>
               <xsl:if test="not(. instance of map(*)) or not(.?attribute instance of xs:string) or normalize-space(.?attribute) = ''
                             or not(.?path instance of xs:string)">
                  <xsl:call-template name="config-error"><xsl:with-param name="text">repository-connector.json: sync entry <xsl:value-of select="$i"/>, property <xsl:value-of select="$n"/> needs an "attribute" and a "path" (both text).</xsl:with-param></xsl:call-template>
               </xsl:if>
               <xsl:if test="exists(.?sync) and not(.?sync instance of xs:boolean)">
                  <xsl:call-template name="config-error"><xsl:with-param name="text">repository-connector.json: sync entry <xsl:value-of select="$i"/>: "sync" for "<xsl:value-of select=".?attribute"/>" must be true or false (without quotes).</xsl:with-param></xsl:call-template>
               </xsl:if>
               <xsl:if test="not(matches(normalize-space(.?path), '^[^.\s]([^.]*[^.\s])?(\.[^.\s]([^.]*[^.\s])?)*$'))">
                  <xsl:call-template name="config-error"><xsl:with-param name="text">repository-connector.json: sync entry <xsl:value-of select="$i"/>: path "<xsl:value-of select=".?path"/>" for "<xsl:value-of select=".?attribute"/>" must be names separated by dots, such as items.metadata.spec.definition or metadata.relations.type_apiProvided.target.</xsl:with-param></xsl:call-template>
               </xsl:if>
               <xsl:if test="exists(.?match) and (not(.?match instance of xs:string) or .?match = '')">
                  <xsl:call-template name="config-error"><xsl:with-param name="text">repository-connector.json: sync entry <xsl:value-of select="$i"/>: "match" for "<xsl:value-of select=".?attribute"/>" must be a regular expression (text), such as "[^/]+$".</xsl:with-param></xsl:call-template>
               </xsl:if>
               <xsl:if test="exists(.?match)">
                  <xsl:variable name="match" select=".?match"/>
                  <xsl:variable name="attr" select=".?attribute"/>
                  <!-- ";j": checked with Java's own regular expressions, as the plugin uses them -->
                  <xsl:variable name="check" as="xs:string">
                     <xsl:try select="string(matches('', $match, ';j'))">
                        <xsl:catch select="'error: ' || $err:description"/>
                     </xsl:try>
                  </xsl:variable>
                  <xsl:if test="starts-with($check, 'error: ')">
                     <xsl:call-template name="config-error"><xsl:with-param name="text">repository-connector.json: sync entry <xsl:value-of select="$i"/>: "match" for "<xsl:value-of select="$attr"/>" is not a valid regular expression: <xsl:value-of select="substring-after($check, 'error: ')"/></xsl:with-param></xsl:call-template>
                  </xsl:if>
               </xsl:if>
               <xsl:variable name="attribute" select="normalize-space(.?attribute)"/>
               <xsl:if test="exists($paths[position() lt $n][normalize-space(string(.?attribute)) = $attribute])">
                  <xsl:call-template name="config-error"><xsl:with-param name="text">repository-connector.json: sync entry <xsl:value-of select="$i"/> lists the attribute "<xsl:value-of select="$attribute"/>" more than once in "properties".</xsl:with-param></xsl:call-template>
               </xsl:if>
            </xsl:for-each>
            <xsl:for-each select="$resolved">
               <sync elementType="{.}" sourceType="{$entry?sourceType}" sourceFilter="{$entry?sourceFilter}">
                  <xsl:if test="exists($entry?displayName)">
                     <xsl:attribute name="displayName" select="normalize-space($entry?displayName)"/>
                  </xsl:if>
                  <xsl:if test="exists($entry?itemName)">
                     <xsl:attribute name="itemName" select="normalize-space($entry?itemName)"/>
                  </xsl:if>
                  <xsl:if test="exists($entry?differentiator)">
                     <xsl:attribute name="differentiator" select="normalize-space($entry?differentiator)"/>
                  </xsl:if>
                  <xsl:for-each select="$paths">
                     <property attribute="{normalize-space(.?attribute)}" path="{normalize-space(.?path)}" sync="{.?sync = true()}">
                        <xsl:if test="exists(.?match)">
                           <xsl:attribute name="match" select=".?match"/>
                        </xsl:if>
                     </property>
                  </xsl:for-each>
               </sync>
            </xsl:for-each>
         </xsl:for-each>
      </repositoryConnector>
   </xsl:template>
</xsl:stylesheet>
