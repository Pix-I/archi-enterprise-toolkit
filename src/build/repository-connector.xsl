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

  Every other sourceConfig entry than "source" and "authentication" is sent as an HTTP header.

  "backstage" is optional: reading the Backstage software catalog (Backstage catalog...,
  Load from Backstage, Open in Backstage), with the source and headers of sourceConfig:
    "backstage": { "catalogPath": "api/catalog/", "webUrl": "http://127.0.0.1:3000/",
                   "refProperty": "backstage-ref" }
  "catalogPath" (default "api/catalog/") is the catalog API, after the source. "webUrl" is
  Backstage's web address, for Open in Backstage (optional). "refProperty" (default
  "backstage-ref") is the property that ties an element to its catalog entity
  (e.g. component:default/crm). Written as <backstage catalogPath webUrl refProperty/>.
  elementType is an Archi element name in PascalCase (ApplicationComponent) or
  kebab-case (application-component), or a group such as $ApplicationElements$.

  The input document is ignored. XSLT 3.0: run by Saxon-HE at build time (see pom.xml).
-->
<xsl:stylesheet version="3.0"
      xmlns:xsl="http://www.w3.org/1999/XSL/Transform"
      xmlns:xs="http://www.w3.org/2001/XMLSchema"
      xmlns:err="http://www.w3.org/2005/xqt-errors"
      xmlns:map="http://www.w3.org/2005/xpath-functions/map"
      exclude-result-prefixes="#all">
   <xsl:output method="xml" encoding="UTF-8" indent="yes"/>

   <!-- $groups and $allElements: Archi's element names -->
   <xsl:include href="archi-elements.xsl"/>

   <xsl:param name="connector" as="xs:string" required="yes"/>

   <xsl:variable name="types" select="($allElements, 'Grouping', 'Junction')"/>

   <xsl:template match="/">
      <xsl:variable name="config" select="parse-json(unparsed-text($connector))"/>
      <xsl:if test="not($config instance of map(*))
                    or not($config?sourceConfig instance of map(*))
                    or not($config?sync instance of array(*))">
         <xsl:message terminate="yes">repository-connector.json: the file must be an object with a "sourceConfig" object and a "sync" array.</xsl:message>
      </xsl:if>
      <xsl:variable name="sourceConfig" select="$config?sourceConfig"/>
      <xsl:variable name="source" select="normalize-space(string($sourceConfig?source))"/>
      <xsl:if test="not(matches($source, '^https?://[^/:\s]+(:[0-9]+)?(/.*)?$'))">
         <xsl:message terminate="yes">repository-connector.json: sourceConfig "source" must be an http(s) URL such as http://127.0.0.1:8000/, not "<xsl:value-of select="$source"/>".</xsl:message>
      </xsl:if>

      <xsl:variable name="authentication" select="if (exists($sourceConfig?authentication)) then $sourceConfig?authentication else 'none'"/>
      <xsl:if test="not($authentication instance of xs:string) or not($authentication = ('none', 'windows'))">
         <xsl:message terminate="yes">repository-connector.json: sourceConfig "authentication" must be "none" or "windows" (Windows sign-in: Negotiate, with Kerberos or NTLM), not "<xsl:value-of select="$authentication"/>".</xsl:message>
      </xsl:if>

      <repositoryConnector source="{$source}" authentication="{$authentication}">
         <xsl:for-each select="sort(map:keys($sourceConfig)[not(. = ('source', 'authentication'))])">
            <xsl:variable name="name" select="."/>
            <xsl:if test="not($sourceConfig($name) instance of xs:string) or not(matches($name, '^[A-Za-z0-9!#$%&amp;''*+.^_`|~-]+$'))">
               <xsl:message terminate="yes">repository-connector.json: sourceConfig "<xsl:value-of select="$name"/>" must be a header name with a text value.</xsl:message>
            </xsl:if>
            <header name="{$name}" value="{$sourceConfig($name)}"/>
         </xsl:for-each>

         <xsl:if test="exists($config?backstage)">
            <xsl:variable name="backstage" select="$config?backstage"/>
            <xsl:if test="not($backstage instance of map(*))">
               <xsl:message terminate="yes">repository-connector.json: "backstage" must be an object, e.g. { "catalogPath": "api/catalog/", "webUrl": "http://127.0.0.1:3000/" }.</xsl:message>
            </xsl:if>
            <xsl:for-each select="map:keys($backstage)[not(. = ('catalogPath', 'webUrl', 'refProperty', 'description'))]">
               <xsl:message terminate="yes">repository-connector.json: "backstage" has an unknown key "<xsl:value-of select="."/>". Use "catalogPath", "webUrl" and "refProperty".</xsl:message>
            </xsl:for-each>
            <xsl:for-each select="('catalogPath', 'webUrl', 'refProperty')">
               <xsl:if test="exists($backstage(.)) and not($backstage(.) instance of xs:string)">
                  <xsl:message terminate="yes">repository-connector.json: "backstage" "<xsl:value-of select="."/>" must be text.</xsl:message>
               </xsl:if>
            </xsl:for-each>
            <xsl:variable name="catalogPath" select="if (exists($backstage?catalogPath)) then normalize-space($backstage?catalogPath) else 'api/catalog/'"/>
            <xsl:variable name="webUrl" select="normalize-space(string($backstage?webUrl))"/>
            <xsl:variable name="refProperty" select="if (exists($backstage?refProperty)) then normalize-space($backstage?refProperty) else 'backstage-ref'"/>
            <xsl:if test="matches($catalogPath, '^[a-zA-Z]+:') or contains($catalogPath, ' ')">
               <xsl:message terminate="yes">repository-connector.json: "backstage" "catalogPath" is the path after the source (e.g. api/catalog/), not "<xsl:value-of select="$catalogPath"/>".</xsl:message>
            </xsl:if>
            <xsl:if test="$webUrl != '' and not(matches($webUrl, '^https?://[^/\s]+'))">
               <xsl:message terminate="yes">repository-connector.json: "backstage" "webUrl" must be an http(s) URL such as http://127.0.0.1:3000/, not "<xsl:value-of select="$webUrl"/>".</xsl:message>
            </xsl:if>
            <xsl:if test="$refProperty = ''">
               <xsl:message terminate="yes">repository-connector.json: "backstage" "refProperty" can't be empty.</xsl:message>
            </xsl:if>
            <backstage catalogPath="{replace($catalogPath, '^/+', '') || (if ($catalogPath = '' or ends-with($catalogPath, '/')) then '' else '/')}"
                  webUrl="{if ($webUrl = '' or ends-with($webUrl, '/')) then $webUrl else $webUrl || '/'}"
                  refProperty="{$refProperty}"/>
         </xsl:if>

         <xsl:for-each select="$config?sync?*">
            <xsl:variable name="i" select="position()"/>
            <xsl:if test="not(. instance of map(*))
                          or not(.?elementType instance of xs:string)
                          or not(.?sourceType instance of xs:string)
                          or not(.?sourceFilter instance of xs:string)">
               <xsl:message terminate="yes">repository-connector.json: sync entry <xsl:value-of select="$i"/> needs "elementType", "sourceType" and "sourceFilter" (all text).</xsl:message>
            </xsl:if>
            <xsl:if test="count(tokenize(.?sourceFilter, '%', 'q')) mod 2 = 0">
               <xsl:message terminate="yes">repository-connector.json: sync entry <xsl:value-of select="$i"/> has an unclosed % in sourceFilter "<xsl:value-of select=".?sourceFilter"/>".</xsl:message>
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
                     <xsl:message terminate="yes">repository-connector.json: sync entry <xsl:value-of select="$i"/> has unknown elementType "<xsl:value-of select="$raw"/>". Use an Archi element name such as application-component or ApplicationComponent, or a group such as $ApplicationElements$.</xsl:message>
                  </xsl:otherwise>
               </xsl:choose>
            </xsl:variable>
            <xsl:if test="exists($entry?paths)">
               <xsl:message terminate="yes">repository-connector.json: sync entry <xsl:value-of select="$i"/>: "paths" is now called "properties". Rename it; each entry can also have "sync": true to write the value onto the element.</xsl:message>
            </xsl:if>
            <xsl:if test="exists($entry?properties) and not($entry?properties instance of array(*))">
               <xsl:message terminate="yes">repository-connector.json: sync entry <xsl:value-of select="$i"/>: "properties" must be an array of { "attribute": ..., "path": ..., "sync": true or false }.</xsl:message>
            </xsl:if>
            <xsl:if test="exists($entry?differentiator) and (not($entry?differentiator instance of xs:string)
                          or not(matches(normalize-space($entry?differentiator), '^[^.\s]([^.]*[^.\s])?(\.[^.\s]([^.]*[^.\s])?)*$')))">
               <xsl:message terminate="yes">repository-connector.json: sync entry <xsl:value-of select="$i"/>: "differentiator" must be names separated by dots, such as metadata.name.</xsl:message>
            </xsl:if>
            <xsl:if test="exists($entry?displayName) and (not($entry?displayName instance of xs:string) or normalize-space($entry?displayName) = '')">
               <xsl:message terminate="yes">repository-connector.json: sync entry <xsl:value-of select="$i"/>: "displayName" must be some text.</xsl:message>
            </xsl:if>
            <xsl:if test="exists($entry?itemName) and (not($entry?itemName instance of xs:string)
                          or not(matches(normalize-space($entry?itemName), '^[^.\s]([^.]*[^.\s])?(\.[^.\s]([^.]*[^.\s])?)*$')))">
               <xsl:message terminate="yes">repository-connector.json: sync entry <xsl:value-of select="$i"/>: "itemName" must be names separated by dots, such as metadata.name.</xsl:message>
            </xsl:if>
            <xsl:variable name="paths" select="if (exists($entry?properties)) then $entry?properties?* else ()"/>
            <xsl:for-each select="$paths">
               <xsl:variable name="n" select="position()"/>
               <xsl:if test="not(. instance of map(*)) or not(.?attribute instance of xs:string) or normalize-space(.?attribute) = ''
                             or not(.?path instance of xs:string)">
                  <xsl:message terminate="yes">repository-connector.json: sync entry <xsl:value-of select="$i"/>, property <xsl:value-of select="$n"/> needs an "attribute" and a "path" (both text).</xsl:message>
               </xsl:if>
               <xsl:if test="exists(.?sync) and not(.?sync instance of xs:boolean)">
                  <xsl:message terminate="yes">repository-connector.json: sync entry <xsl:value-of select="$i"/>: "sync" for "<xsl:value-of select=".?attribute"/>" must be true or false (without quotes).</xsl:message>
               </xsl:if>
               <xsl:if test="not(matches(normalize-space(.?path), '^[^.\s]([^.]*[^.\s])?(\.[^.\s]([^.]*[^.\s])?)*$'))">
                  <xsl:message terminate="yes">repository-connector.json: sync entry <xsl:value-of select="$i"/>: path "<xsl:value-of select=".?path"/>" for "<xsl:value-of select=".?attribute"/>" must be names separated by dots, such as items.metadata.spec.definition or metadata.relations.type_apiProvided.target.</xsl:message>
               </xsl:if>
               <xsl:if test="exists(.?match) and (not(.?match instance of xs:string) or .?match = '')">
                  <xsl:message terminate="yes">repository-connector.json: sync entry <xsl:value-of select="$i"/>: "match" for "<xsl:value-of select=".?attribute"/>" must be a regular expression (text), such as "[^/]+$".</xsl:message>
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
                     <xsl:message terminate="yes">repository-connector.json: sync entry <xsl:value-of select="$i"/>: "match" for "<xsl:value-of select="$attr"/>" is not a valid regular expression: <xsl:value-of select="substring-after($check, 'error: ')"/></xsl:message>
                  </xsl:if>
               </xsl:if>
               <xsl:variable name="attribute" select="normalize-space(.?attribute)"/>
               <xsl:if test="exists($paths[position() lt $n][normalize-space(string(.?attribute)) = $attribute])">
                  <xsl:message terminate="yes">repository-connector.json: sync entry <xsl:value-of select="$i"/> lists the attribute "<xsl:value-of select="$attribute"/>" more than once in "properties".</xsl:message>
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
